"""Export the pinned MIT ZipDepth Base (mobile upsampling head) to a static LiteRT graph.

Architecture and trained parameters © 2026 Fabio Tosi, MIT. The export uses
NHWC activations, FP16 constants and float32 arithmetic. See model-licenses/.
"""

import collections
import io
import pickle
import zipfile

import flatbuffers
import numpy as np
import tflite as schema


class _CheckpointReader(pickle.Unpickler):
    """Read contiguous tensor storage from the already SHA-verified upstream checkpoint."""

    def __init__(self, archive):
        self.archive = archive
        (name,) = (name for name in archive.namelist() if name.endswith("/data.pkl"))
        self.prefix = name.removesuffix("data.pkl")
        super().__init__(io.BytesIO(archive.read(name)))

    def find_class(self, module, name):
        allowed = {
            ("collections", "OrderedDict"): collections.OrderedDict,
            ("torch", "FloatStorage"): "<f4",
            ("torch", "LongStorage"): "<i8",
            ("torch._utils", "_rebuild_tensor_v2"): self.tensor,
        }
        return allowed[module, name]

    def persistent_load(self, identifier):
        tag, dtype, key, _, count = identifier
        if tag != "storage" or not key.isdigit():
            raise ValueError("Unexpected checkpoint storage")
        return np.frombuffer(self.archive.read(self.prefix + "data/" + key), dtype=dtype, count=count)

    @staticmethod
    def tensor(storage, offset, shape, stride, *_):
        result = storage[offset : offset + int(np.prod(shape))].reshape(shape)
        if any(
            size > 1 and step * storage.itemsize != actual
            for size, step, actual in zip(shape, stride, result.strides)
        ):
            raise ValueError("Non-contiguous checkpoint tensor")
        return result


class Graph:
    def __init__(self):
        self.builder = flatbuffers.Builder(1024)
        self.buffers = [self.table("Buffer")]
        self.tensors = []
        self.shapes = []
        self.ops = []
        self.codes = {}
        self.constants = {}

    def table(self, kind, **fields):
        getattr(schema, kind + "Start")(self.builder)
        for name, value in fields.items():
            getattr(schema, kind + "Add" + name)(self.builder, value)
        return getattr(schema, kind + "End")(self.builder)

    def ints(self, values):
        return self.builder.CreateNumpyVector(np.asarray(values, dtype="<i4"))

    def offsets(self, values):
        self.builder.StartVector(4, len(values), 4)
        for value in reversed(values):
            self.builder.PrependUOffsetTRelative(value)
        return self.builder.EndVector()

    def tensor(self, shape, dtype=schema.TensorType.FLOAT32, buffer=0, name=""):
        i = len(self.tensors)
        self.shapes.append(tuple(shape))
        self.tensors.append(
            self.table(
                "Tensor",
                Shape=self.ints(shape),
                Type=dtype,
                Buffer=buffer,
                Name=self.builder.CreateString(name or f"t{i}"),
            )
        )
        return i

    def constant(self, values, *, integer=False):
        arr = np.array(values, dtype="<i4" if integer else "<f2")
        key = (arr.shape, arr.dtype.str, arr.tobytes())
        if key in self.constants:
            return self.constants[key]
        self.buffers.append(self.table("Buffer", Data=self.builder.CreateByteVector(key[2])))
        kind = schema.TensorType.INT32 if integer else schema.TensorType.FLOAT16
        i = self.tensor(arr.shape, kind, len(self.buffers) - 1)
        if not integer:
            i = self.op("DEQUANTIZE", [i], arr.shape, version=2)
        self.constants[key] = i
        return i

    def op(self, name, inputs, shape, options=None, version=1, **fields):
        builtin = getattr(schema.BuiltinOperator, name)
        key = (builtin, version)
        if key not in self.codes:
            self.codes[key] = self.table(
                "OperatorCode", DeprecatedBuiltinCode=min(127, builtin), BuiltinCode=builtin, Version=version
            )
        out = self.tensor(shape)
        args = {}
        if options:
            args = dict(
                BuiltinOptionsType=getattr(schema.BuiltinOptions, options),
                BuiltinOptions=self.table(options, **fields),
            )
        self.ops.append(
            self.table(
                "Operator",
                OpcodeIndex=list(self.codes).index(key),
                Inputs=self.ints(inputs),
                Outputs=self.ints([out]),
                **args,
            )
        )
        return out

    def binary(self, name, left, right):
        shape = np.broadcast_shapes(self.shapes[left], self.shapes[right])
        return self.op(name, [left, right], shape, name.title() + "Options")

    def reduce(self, name, x, axes):
        shape = [1 if i in axes else n for i, n in enumerate(self.shapes[x])]
        return self.op(name, [x, self.constant(axes, integer=True)], shape, "ReducerOptions", KeepDims=True)

    def reshape(self, x, shape):
        return self.op("RESHAPE", [x, self.constant(shape, integer=True)], shape, "ReshapeOptions")

    def resize(self, x, target, bilinear=True):
        _, h, w, _ = self.shapes[target]
        shape = (1, h, w, self.shapes[x][-1])
        name = "RESIZE_BILINEAR" if bilinear else "RESIZE_NEAREST_NEIGHBOR"
        options = "ResizeBilinearOptions" if bilinear else "ResizeNearestNeighborOptions"
        return self.op(
            name,
            [x, self.constant([h, w], integer=True)],
            shape,
            options,
            version=3 if bilinear else 1,
            HalfPixelCenters=bilinear,
            AlignCorners=False,
        )

    def pool(self, x, size, stride=1):
        n, h, w, c = self.shapes[x]
        maximum = stride == 1
        return self.op(
            "MAX_POOL_2D" if maximum else "AVERAGE_POOL_2D",
            [x],
            (n, h // stride, w // stride, c),
            "Pool2DOptions",
            Padding=schema.Padding.SAME if maximum else schema.Padding.VALID,
            StrideW=stride,
            StrideH=stride,
            FilterWidth=size,
            FilterHeight=size,
        )

    def finish(self, image, depth):
        graph = self.table(
            "SubGraph",
            Name=self.builder.CreateString("ZipDepth Base"),
            Tensors=self.offsets(self.tensors),
            Inputs=self.ints([image]),
            Outputs=self.ints([depth]),
            Operators=self.offsets(self.ops),
        )
        model = self.table(
            "Model",
            Version=3,
            OperatorCodes=self.offsets(list(self.codes.values())),
            Subgraphs=self.offsets([graph]),
            Buffers=self.offsets(self.buffers),
        )
        self.builder.Finish(model, file_identifier=b"TFL3")
        return self.builder.Output()


class ZipDepth(Graph):
    def __init__(self, weights):
        super().__init__()
        self.weights = weights

    def bn(self, name):
        w = self.weights
        scale = w[name + ".weight"].astype(np.float64) / np.sqrt(
            w[name + ".running_var"].astype(np.float64) + 1e-5
        )
        return scale, w[name + ".bias"] - w[name + ".running_mean"] * scale

    def kernel(self, conv, bn=None):
        w = self.weights[conv + ".weight"].astype(np.float64)
        bias = self.weights.get(conv + ".bias", np.zeros(w.shape[0]))
        if bn:
            scale, shift = self.bn(bn)
            w *= scale[:, None, None, None]
            bias = bias * scale + shift
        return w, bias

    def convolution(self, x, kernel, stride=1, dilation=1, relu=False):
        weight, bias = kernel
        n, h, w, channels = self.shapes[x]
        out, inputs, k, _ = weight.shape
        depthwise = inputs == 1 and channels == out and channels != 1
        # PyTorch puts one padding sample on the left/top of stride-two 3x3
        # convolutions. LiteRT SAME on an even image puts that sample on the opposite side.
        padding = schema.Padding.SAME
        if stride == 2:
            pads = self.constant([[0, 0], [1, 0], [1, 0], [0, 0]], integer=True)
            x = self.op("PAD", [x, pads], (n, h + 1, w + 1, channels), "PadOptions")
            padding = schema.Padding.VALID
        axes = (1, 2, 3, 0) if depthwise else (0, 2, 3, 1)
        args = [x, self.constant(weight.transpose(axes)), self.constant(bias)]
        options = dict(
            Padding=padding,
            StrideH=stride,
            StrideW=stride,
            DilationHFactor=dilation,
            DilationWFactor=dilation,
            FusedActivationFunction=(
                schema.ActivationFunctionType.RELU if relu else schema.ActivationFunctionType.NONE
            ),
        )
        shape = (n, h // stride, w // stride, out)
        if depthwise:
            return self.op(
                "DEPTHWISE_CONV_2D",
                args,
                shape,
                "DepthwiseConv2DOptions",
                version=2,
                DepthMultiplier=1,
                **options,
            )
        return self.op("CONV_2D", args, shape, "Conv2DOptions", **options)

    def conv(self, x, name, bn=None, **options):
        return self.convolution(x, self.kernel(name, bn), **options)

    def conv_bn(self, x, name, **options):
        return self.conv(x, name + ".conv", name + ".bn", relu=True, **options)

    def rep(self, x, name, stride=1):
        big, bias = self.kernel(name + ".branch_3x3.0", name + ".branch_3x3.1")
        small, b = self.kernel(name + ".branch_1x1.0", name + ".branch_1x1.1")
        big[:, :, 1, 1] += small[:, :, 0, 0]
        if stride == 1:
            index = np.arange(big.shape[0])
            big[index, index, 1, 1] += 1
        return self.convolution(x, (big, bias + b), stride=stride, relu=True)

    def activation(self, kind, x):
        return self.op(kind, [x], self.shapes[x])

    def multiscale(self, x):
        p = "encoder.stage2.2"
        a = self.conv(x, p + ".branch1")
        b = self.conv(x, p + ".branch2", dilation=2)
        return self.binary("ADD", x, self.normalize(self.binary("ADD", a, b), p + ".bn"))

    def normalize(self, x, name):
        scale, shift = self.bn(name)
        return self.binary("ADD", self.binary("MUL", x, self.constant(scale)), self.constant(shift))

    def fusion(self, high, low, name):
        low = self.conv(self.resize(low, high), name + ".proj_low")
        high = self.conv(high, name + ".proj_high")
        return self.activation("RELU", self.normalize(self.binary("ADD", high, low), name + ".bn"))

    def export(self):
        image = self.tensor((1, 288, 512, 3), name="rgb_0_to_1")
        x = self.binary("SUB", image, self.constant(self.weights["mean"].ravel()))
        x = self.binary("DIV", x, self.constant(self.weights["std"].ravel()))
        half = self.conv_bn(x, "encoder.stem_half", stride=2)
        x = self.conv_bn(half, "encoder.stem_quarter", stride=2)
        l1 = self.rep(self.rep(x, "encoder.stage1.0"), "encoder.stage1.1")
        x = self.rep(l1, "encoder.down2", stride=2)
        x = self.multiscale(self.rep(self.rep(x, "encoder.stage2.0"), "encoder.stage2.1"))
        strips = self.binary("ADD", self.reduce("MEAN", x, [1]), self.reduce("MEAN", x, [2]))
        gate = self.conv(strips, "encoder.stage2.3.gate_conv.0", "encoder.stage2.3.gate_conv.1")
        l2 = self.binary("MUL", x, self.activation("LOGISTIC", gate))
        x = self.rep(l2, "encoder.down3", stride=2)
        for i in range(6):
            x = self.rep(x, f"encoder.stage3.{i}")
        squeeze = self.conv(self.reduce("MEAN", x, [1, 2]), "encoder.stage3.6.fc.0", relu=True)
        x = self.binary("MUL", x, self.activation("LOGISTIC", self.conv(squeeze, "encoder.stage3.6.fc.2")))
        p = "encoder.stage3.7"
        _, h, w, _ = self.shapes[x]
        mask = self.reshape(self.conv(x, p + ".context_weight"), (1, h * w))
        mask = self.op("SOFTMAX", [mask], (1, h * w), "SoftmaxOptions", Beta=1.0)
        ctx = self.reduce("SUM", self.binary("MUL", x, self.reshape(mask, (1, h, w, 1))), [1, 2])
        ctx = self.conv(ctx, p + ".transform.0", p + ".transform.1", relu=True)
        l3 = self.binary("ADD", x, self.conv(ctx, p + ".transform.3"))
        x = self.rep(l3, "encoder.down4", stride=2)
        x = self.rep(self.rep(x, "encoder.stage4.0"), "encoder.stage4.1")
        levels = [self.conv_bn(x, "encoder.spp.cv1")]
        for _ in range(3):
            levels.append(self.pool(levels[-1], 5))
        n, h, w, c = self.shapes[levels[0]]
        x = self.op("CONCATENATION", levels, (n, h, w, 4 * c), "ConcatenationOptions", Axis=3)
        l4 = self.conv_bn(x, "encoder.spp.cv2")
        scale = self.constant(0.3)
        lo = self.resize(self.conv(l4, "encoder.cross_scale.low_to_high"), l3, bilinear=False)
        hi = self.pool(self.conv(l3, "encoder.cross_scale.high_to_low"), 2, 2)
        l3 = self.binary("ADD", l3, self.binary("MUL", scale, lo))
        l4 = self.binary("ADD", l4, self.binary("MUL", scale, hi))
        x = self.conv_bn(l4, "decoder.proj4")
        for skip, name in [(l3, "fuse3"), (l2, "fuse2"), (l1, "fuse1"), (half, "fuse_half")]:
            x = self.fusion(skip, x, "decoder." + name)
        depth = self.conv(x, "decoder.head_half")
        name = "decoder.convex_up.where_conv"
        a = self.conv(x, name + ".0", name + ".1", relu=True)
        a = self.conv(a, name + ".3", name + ".4", relu=True)
        a = self.activation("LOGISTIC", self.resize(self.conv(a, name + ".6"), image))
        nearest = self.binary("MUL", a, self.resize(depth, image, bilinear=False))
        linear = self.binary("MUL", self.binary("SUB", self.constant(1.0), a), self.resize(depth, image))
        return self.finish(image, self.activation("RELU", self.binary("ADD", nearest, linear)))


def export(checkpoint):
    with zipfile.ZipFile(checkpoint) as archive:
        weights = _CheckpointReader(archive).load()
    return ZipDepth(weights).export()
