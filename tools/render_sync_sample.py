# OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); package relocated; logic unchanged.
"""Add three time-coded picture and sound cues to our four-second motion study."""

import argparse
import hashlib
import json
import math
import os
import shutil
import statistics
import struct
import subprocess
import tempfile
import wave
from array import array
from pathlib import Path

RAW = Path(__file__).resolve().parent.parent / "app/src/main/res/raw"
SOURCE = RAW / "sample_motion.webm"
OUTPUT = RAW / "sample_sync.mp4"
WIDTH, HEIGHT, FPS, FRAMES = 480, 270, 24, 96
SAMPLE_RATE = 48_000
TONE_FRAMES = 3
LAMP_Y = 29
# Source frame, lamp x-coordinate, fundamental frequency in hertz.
CUES = ((18, 31, 392.), (48, 49, 493.88), (78, 67, 587.33))
FFMPEG = ["ffmpeg", "-hide_banner", "-loglevel", "error", "-threads", "1"]


def decoded_rgb(path):
    return subprocess.check_output(FFMPEG + [
        "-i", str(path), "-map", "0:v:0", "-pix_fmt", "rgb24",
        "-threads", "1", "-f", "rawvideo", "-",
    ])


def coverage(signed_distance):
    return max(0., min(1., .5 - signed_distance))


def capsule(x, y, left, right, center_y, radius):
    closest = min(right, max(left, x))
    return coverage(math.hypot(x - closest, y - center_y) - radius)


def mix(under, over, alpha):
    return tuple(round(back + alpha * (front - back)) for back, front in zip(under, over))


def mark_frames(pixels):
    span = WIDTH * HEIGHT * 3
    if len(pixels) != FRAMES * span:
        raise ValueError("Expected the original four-second, 24 fps RGB sequence")
    for frame in range(FRAMES):
        pointer = 23 + 48 * frame / (FRAMES - 1)
        for y in range(14, 48):
            for x in range(14, 84):
                px, py = x + .5, y + .5
                plate = capsule(px, py, 31, 67, 30, 14)
                if not plate:
                    continue
                offset = frame * span + (y * WIDTH + x) * 3
                base = pixels[offset:offset + 3]
                shade = (53 - (y - 15) * .32, 73 - (y - 15) * .29, 73 - (y - 15) * .26)
                color = mix(base, shade, .91 * plate)
                rail = capsule(px, py, 23, 71, 39.5, .6)
                color = mix(color, (129, 150, 145), rail * .8)
                color = mix(color, (222, 231, 208), capsule(px, py, pointer - .6, pointer + .6, 39.5, 1.2))
                for start, center, _ in CUES:
                    lit = start <= frame < start + TONE_FRAMES
                    distance = math.hypot(px - center, py - LAMP_Y)
                    if lit:
                        color = mix(color, (178, 215, 178), .30 * math.exp(-distance**2 / 34))
                    color = mix(color, (112, 142, 134), coverage(distance - 4.8))
                    face = (238, 244, 203) if lit else (72, 97, 91)
                    color = mix(color, face, coverage(distance - 3.9))
                pixels[offset:offset + 3] = bytes(color)


def make_audio(path):
    waveform = bytearray(2 * FRAMES * SAMPLE_RATE // FPS)
    count = TONE_FRAMES * SAMPLE_RATE // FPS
    for frame, _, frequency in CUES:
        first_sample = frame * SAMPLE_RATE // FPS
        for idx in range(count):
            t = idx / SAMPLE_RATE
            phase = 2 * math.pi * frequency * t
            attack = .5 - .5 * math.cos(math.pi * min(1, t / .007))
            release = .5 - .5 * math.cos(math.pi * min(1, (count - 1 - idx) / (.026 * SAMPLE_RATE)))
            note = math.sin(phase) + .13 * math.sin(2 * phase) + .035 * math.sin(3 * phase)
            level = .105 * attack * math.exp(-t / .105) * release
            struct.pack_into("<h", waveform, (first_sample + idx) * 2, round(32767 * note * level))
    with wave.open(str(path), "wb") as pcm:
        pcm.setparams((1, 2, SAMPLE_RATE, 0, "NONE", "not compressed"))
        pcm.writeframes(waveform)


def probe(path, options):
    data = subprocess.check_output([
        "ffprobe", "-v", "error", *options, "-of", "json", str(path),
    ])
    return json.loads(data)


def dbfs(value):
    return round(20 * math.log10(max(value, 1e-10) / 32768.), 2)


def rms(samples):
    return math.sqrt(sum(x * x for x in samples) / len(samples))


def estimate_frequency(samples):
    crossings = [n - v / (samples[n + 1] - v) for n, v in enumerate(samples[:-1])
                 if v <= 0 < samples[n + 1]]
    if len(crossings) < 10:
        raise ValueError("Audio cue has too few fundamental periods")
    return (len(crossings) - 1) * SAMPLE_RATE / (crossings[-1] - crossings[0])


def verify(path):
    metadata = probe(path, ["-show_streams", "-show_format"])
    streams = metadata["streams"]
    if len(streams) != 2:
        raise ValueError("Expected exactly one picture and one sound track")
    video = next(s for s in streams if s["codec_type"] == "video")
    audio = next(s for s in streams if s["codec_type"] == "audio")
    video_info = (video["codec_name"], video["pix_fmt"], video["width"], video["height"], video["avg_frame_rate"])
    audio_info = (audio["codec_name"], audio["profile"], audio["channels"], int(audio["sample_rate"]))
    if video_info != ("h264", "yuv420p", WIDTH, HEIGHT, "24/1") or audio_info != ("aac", "LC", 1, SAMPLE_RATE):
        raise ValueError("Unexpected encoded track format")
    if float(metadata["format"]["duration"]) != FRAMES / FPS or path.stat().st_size >= 1_000_000:
        raise ValueError("Sample duration or byte budget mismatch")
    if float(audio["start_time"]) != 0 or float(video["start_time"]) != 0:
        raise ValueError("Picture and sound tracks must start at timeline origin")

    times = [float(frame["best_effort_timestamp_time"]) for frame in probe(path, [
        "-select_streams", "v:0", "-show_frames", "-show_entries", "frame=best_effort_timestamp_time",
    ])["frames"]]
    frames = decoded_rgb(path)
    stride = WIDTH * HEIGHT * 3
    if len(frames) != FRAMES * stride or len(times) != FRAMES:
        raise ValueError("Unexpected count of decoded picture frames")
    if any(abs(t - n / FPS) > .000001 for n, t in enumerate(times)):
        raise ValueError("Unexpected gaps in decoded picture timestamps")

    decoded = subprocess.check_output(FFMPEG + [
        "-i", str(path), "-map", "0:a:0", "-ar", str(SAMPLE_RATE), "-ac", "1",
        "-c:a", "pcm_s16le", "-f", "s16le", "-",
    ])
    pcm = array("h")
    pcm.frombytes(decoded)
    if os.sys.byteorder != "little":
        pcm.byteswap()
    if len(pcm) < FRAMES * SAMPLE_RATE // FPS:
        raise ValueError("Audio ends before the last video frame")
    step = SAMPLE_RATE // 1000
    # Millisecond RMS gates are stable under AAC priming and low-level decode noise.
    sound = [dbfs(rms(pcm[n:n + step])) > -52 for n in range(0, len(pcm) - step + 1, step)]
    results = []
    for frame, center, frequency in CUES:
        offsets = [(y * WIDTH + x) * 3 + 1 for y in range(LAMP_Y - 2, LAMP_Y + 3)
                   for x in range(center - 2, center + 3)]
        green = [statistics.mean(frames[i * stride + offset] for offset in offsets) for i in range(FRAMES)]
        on = [n for n, value in enumerate(green) if value > 180]
        if on != list(range(frame, frame + TONE_FRAMES)):
            raise ValueError(f"Decoded lamp at x={center} has unexpected frame edges")
        start_ms = round(times[frame] * 1000)
        sounded = [n for n in range(start_ms - 25, start_ms + 155) if sound[n]]
        if not sounded or abs(sounded[0] - start_ms) > 5 or not 105 <= sounded[-1] - start_ms <= 130:
            raise ValueError("Decoded tone and lamp do not line up")
        section = pcm[(start_ms + 18) * step:(start_ms + 96) * step]
        actual_hz = estimate_frequency(section)
        if abs(actual_hz - frequency) > 2:
            raise ValueError("Decoded note frequency differs from the score")
        results.append({
            "lampCenter": [center, LAMP_Y], "videoFrames": on,
            "lampStartSeconds": times[frame], "lampEndExclusiveSeconds": times[frame + TONE_FRAMES],
            "greenMeanLitMin": round(min(green[n] for n in on), 2),
            "greenMeanIdleMax": round(max(value for n, value in enumerate(green) if n not in on), 2),
            "audioRmsGateStartMs": sounded[0], "audioRmsGateEndExclusiveMs": sounded[-1] + 1,
            "audioMinusLampMs": round(sounded[0] - times[frame] * 1000, 3),
            "measuredHz": round(actual_hz, 2),
        })
    active = [n for n, value in enumerate(sound) if value]
    if any(not any(r["audioRmsGateStartMs"] <= n < r["audioRmsGateEndExclusiveMs"] for r in results) for n in active):
        raise ValueError("Unexpected sound outside the three cue intervals")
    peak = dbfs(max(abs(x) for x in pcm))
    if not -24 <= peak <= -17:
        raise ValueError("Decoded peak level outside the quiet preview range")
    return {
        "sha256": hashlib.sha256(path.read_bytes()).hexdigest(), "bytes": path.stat().st_size,
        "durationSeconds": FRAMES / FPS, "video": list(video_info), "videoFrames": len(times),
        "audio": list(audio_info), "decodedPeakDbFS": peak, "wholeClipRmsDbFS": dbfs(rms(pcm)),
        "audioRmsGateDbFS": -52, "audioRmsWindowMs": 1, "cues": results,
    }


def build():
    with tempfile.TemporaryDirectory() as directory:
        audio = Path(directory) / "tones.wav"
        output = Path(directory) / "sample.mp4"
        make_audio(audio)
        pictures = bytearray(decoded_rgb(SOURCE))
        mark_frames(pictures)
        subprocess.run(FFMPEG + [
            "-f", "rawvideo", "-pixel_format", "rgb24", "-video_size", f"{WIDTH}x{HEIGHT}",
            "-framerate", str(FPS), "-i", "-", "-i", str(audio), "-map", "0:v", "-map", "1:a",
            "-vf", "scale=in_range=full:out_range=tv:out_color_matrix=bt709,format=yuv420p",
            "-c:v", "libx264", "-crf", "18", "-profile:v", "main", "-level", "3.0", "-g", str(FPS),
            "-threads", "1", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
            "-c:a", "aac", "-b:a", "96k", "-movflags", "+faststart", "-map_metadata", "-1", str(output),
        ], input=pictures, check=True)
        result = verify(output)
        with tempfile.NamedTemporaryFile(dir=RAW, prefix=".sync-", delete=False) as staged:
            temp = Path(staged.name)
            try:
                with output.open("rb") as source:
                    shutil.copyfileobj(source, staged)
                staged.flush()
                temp.chmod(0o644)
                temp.replace(OUTPUT)
            finally:
                temp.unlink(missing_ok=True)
        return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Decode and verify the bundled sample without rebuilding")
    args = parser.parse_args()
    print(json.dumps(verify(OUTPUT) if args.check else build(), ensure_ascii=False, indent=2))
