# OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
"""Render a four-second monocular depth-conversion fixture using ray intersections."""
from math import cos, pi, sin, tan
from pathlib import Path
import subprocess

import numpy as np

WIDTH, HEIGHT = 480, 270
FPS, SECONDS = 24, 4
HERE = Path(__file__).resolve().parent


def unit(v):
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-7)


def ellipsoid(center, radii, color, polished=False):
    return np.asarray(center), np.asarray(radii), np.asarray(color) / 255, polished


def render(phase):
    # Independent near and far motion plus a short camera truck makes occlusion visible.
    shapes = [
        ellipsoid((1.36 * sin(phase), .38, -.46), (.38, .38, .38), (52, 117, 113), True),
        ellipsoid((-.28, .67, 1.45), (.67, .67, .67), (221, 172, 130)),
        ellipsoid((1.05 - .09 * sin(phase), .40, 2.13), (.41, .40, .41), (229, 212, 177)),
        ellipsoid((-1.08, .12, 2.86), (.56, .12, .56), (154, 179, 173)),
        ellipsoid((-1.08, .29, 2.86), (.48, .12, .48), (180, 197, 185)),
        ellipsoid((-1.08, .46, 2.86), (.38, .12, .38), (200, 210, 197)),
    ]
    camera = np.array((.16 * cos(phase), 1.10, -4.32))
    forward = unit(np.asarray((0., .55, .70)) - camera)
    right = unit(np.cross((0., 1., 0.), forward))
    up = np.cross(forward, right)
    yy, xx = np.mgrid[0:HEIGHT, 0:WIDTH]
    # The vertical field of view is 28 degrees.
    extent = tan(14 * pi / 180)
    rays = unit(
        forward
        + (((xx + .5) * 2 - WIDTH) / HEIGHT * extent)[..., None] * right
        + ((1 - (yy + .5) * 2 / HEIGHT) * extent)[..., None] * up
    )
    light = unit(np.array((-.67, .93, -.65)))
    floor = np.broadcast_to((.876, .874, .829), rays.shape).copy()
    ground_hit = rays[..., 1] < -.0001
    ground_depth = -camera[1] / np.minimum(rays[..., 1], -.0001)
    ground = camera + rays * ground_depth[..., None]
    shadow = np.zeros((HEIGHT, WIDTH))
    for center, radii, _, _ in shapes:
        # Project each soft shadow onto the sweep, including contact at the base.
        px = center[0] - center[1] * light[0] / light[1]
        pz = center[2] - center[1] * light[2] / light[1]
        area = ((ground[..., 0] - px) / (radii[0] * 1.33 + .12)) ** 2
        area += ((ground[..., 2] - pz) / (radii[2] * 1.43 + .15)) ** 2
        shadow += np.exp(-2.1 * area) * .28
    floor *= 1 - np.minimum(shadow[..., None], .43)
    coverage = np.where(ground_hit, np.exp(-ground_depth / 23), 0.)[..., None]
    background = np.broadcast_to((.84, .865, .851), rays.shape)
    result = floor * coverage + background * (1 - coverage)
    nearest = np.where(ground_hit, ground_depth, np.inf)
    for center, radii, color, polished in shapes:
        local_camera = (camera - center) / radii
        local_rays = rays / radii
        a = np.sum(local_rays * local_rays, axis=-1)
        b = np.sum(local_camera * local_rays, axis=-1)
        c = np.dot(local_camera, local_camera) - 1.
        discriminant = b * b - a * c
        t = (-b - np.sqrt(np.maximum(discriminant, 0))) / a
        mask = (discriminant >= 0) & (t > 0) & (t < nearest)
        if not mask.any():
            continue
        p = camera + t[mask, None] * rays[mask]
        normal = unit((p - center) / (radii * radii))
        diffuse = np.maximum(normal @ light, 0.)
        sky_fill = normal[:, 1] * .5 + .5
        shine = np.maximum(np.sum(normal * unit(light - rays[mask]), axis=1), 0.)
        # The upper rim picks up the large cool softbox. The ceramic and lacquer
        # use different highlight widths to give the moving foreground a silhouette.
        shade = .64 + .30 * diffuse + .15 * sky_fill
        highlight = .31 * shine ** 36 if polished else .09 * shine ** 13
        result[mask] = np.minimum(color * shade[:, None] + highlight[:, None], 1.)
        nearest[mask] = t[mask]
    return np.rint(np.clip(result, 0, 1) * 255).astype(np.uint8)


if __name__ == "__main__":
    output = HERE.parent / "app/src/main/res/raw/sample_motion.webm"
    output.parent.mkdir(parents=True, exist_ok=True)
    args = [
        "ffmpeg", "-hide_banner", "-loglevel", "error", "-y",
        "-f", "rawvideo", "-pixel_format", "rgb24", "-video_size", f"{WIDTH}x{HEIGHT}",
        "-framerate", str(FPS), "-i", "-", "-an", "-c:v", "libvpx-vp9",
        "-b:v", "0", "-crf", "25", "-threads", "1", "-cpu-used", "5",
        "-pix_fmt", "yuv420p", "-g", str(FPS), str(output),
    ]
    with subprocess.Popen(args, stdin=subprocess.PIPE) as encoder:
        for n in range(FPS * SECONDS):
            phase = (n / (FPS * SECONDS) - .25) * 2 * pi
            encoder.stdin.write(render(phase).tobytes())
        encoder.stdin.close()
        if encoder.wait() != 0:
            raise SystemExit("Could not encode motion sample")
