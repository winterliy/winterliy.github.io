#!/usr/bin/env python3
"""영상 하나를 saehae 드론 상영 파일과 소리 리소스팩으로 바꿉니다.

    python3 convert.py 영상.mp4 이름

ffmpeg가 필요합니다. 영상과 음악은 쓸 권리가 있는 것만 사용하세요.
"""
import argparse, gzip, json, os, re, shutil, struct, subprocess, sys, tempfile, zipfile

a = argparse.ArgumentParser(description="영상을 드론 상영 파일로 바꿉니다.")
a.add_argument("video")
a.add_argument("name", help="/saehae 뒤에 쓸 이름 (영문 소문자, 숫자, -, _)")
a.add_argument("--width", type=int, default=40, help="가로 드론 수 (기본 40)")
a.add_argument("--height", type=int, default=30, help="세로 드론 수 (기본 30)")
a.add_argument("--fps", type=int, default=10, help="초당 장면 수, 최대 20 (기본 10)")
a.add_argument("--threshold", type=int, default=128, help="이 밝기부터 켜짐, 1-255 (기본 128)")
a.add_argument("--invert", action="store_true", help="흑백 뒤집기")
o = a.parse_args()

ffmpeg = os.environ.get("FFMPEG") or shutil.which("ffmpeg")
if not ffmpeg:
    sys.exit("ffmpeg가 없습니다. 맥은 'brew install ffmpeg', 윈도우는 'winget install ffmpeg'로 설치하세요.")
if not re.fullmatch(r"[a-z0-9_-]{1,40}", o.name) or o.name == "stop":
    sys.exit("이름에는 영문 소문자, 숫자, -, _ 만 쓸 수 있습니다. stop은 쓸 수 없습니다.")
if not (1 <= o.width <= 255 and 1 <= o.height <= 255 and o.width * o.height <= 2500 and 1 <= o.fps <= 20):
    sys.exit("드론은 모두 2500대까지, fps는 1-20까지입니다.")
if not os.path.isfile(o.video):
    sys.exit(f"영상 파일을 찾을 수 없습니다: {o.video}")

w, h = o.width, o.height
fit = f"fps={o.fps},scale={w}:{h}:force_original_aspect_ratio=decrease:flags=area,pad={w}:{h}:-1:-1,format=gray"
run = subprocess.run([ffmpeg, "-v", "error", "-i", o.video, "-map", "0:v:0", "-vf", fit, "-f", "rawvideo", "-"], capture_output=True)
raw, size = run.stdout, w * h
count = min(len(raw) // size, 18000, 900 * o.fps)
if run.returncode or not count:
    sys.exit("영상을 읽지 못했습니다.\n" + run.stderr.decode(errors="replace"))

frames = bytearray()
for f in range(count):
    bits = 0
    for v in raw[f * size:(f + 1) * size]:
        bits = bits << 1 | ((v >= o.threshold) != o.invert)
    frames += (bits << -size % 8).to_bytes((size + 7) // 8, "big")
film = f"{o.name}.saehae"
with gzip.open(film, "wb") as out:
    out.write(b"SAE1" + struct.pack(">BBBi", w, h, o.fps, count) + frames + struct.pack(">i", 0))
print(f"{film}: {w}x{h}, {count / o.fps:.0f}초  ->  서버의 plugins/Saehae/shows/ 에 넣으세요")

with tempfile.TemporaryDirectory() as tmp:
    ogg = os.path.join(tmp, "a.ogg")
    # Homebrew's ffmpeg has no libvorbis, so fall back to the encoder built into every ffmpeg.
    for codec in (["libvorbis", "-q:a", "4"], ["vorbis", "-strict", "-2", "-b:a", "160k"]):
        run = subprocess.run([ffmpeg, "-v", "error", "-y", "-i", o.video, "-map", "0:a:0", "-vn", "-t", str(count / o.fps),
                              "-ar", "44100", "-ac", "2", "-c:a", *codec, ogg], capture_output=True)
        if not run.returncode:
            break
    else:
        sys.exit("소리는 만들지 못했습니다. 영상에 소리가 들어 있는지 확인하세요.\n" + run.stderr.decode(errors="replace"))
    pack = f"{o.name}-sound.zip"
    with zipfile.ZipFile(pack, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("pack.mcmeta", json.dumps({"pack": {"description": f"saehae: {o.name}", "min_format": 97, "max_format": 97}}))
        z.writestr("assets/saehae/sounds.json", json.dumps({o.name: {"sounds": [{"name": f"saehae:{o.name}", "stream": True}]}}))
        z.write(ogg, f"assets/saehae/sounds/{o.name}.ogg")
print(f"{pack}  ->  같은 폴더에 넣으면 접속자에게 자동으로 전송됩니다")
