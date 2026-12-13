#!/usr/bin/env python3
"""Pack rendered frames into a bootanimation.zip + preview mp4.

desc.txt layout:
    <w> <h> <fps>
    p 1 0 part0        intro, plays once
    f 0 0 part1 <fade> loop until boot completes, then fade to black

Usage:
    python pack.py --dir phone-z60u-aurora
    python pack.py --dir phone-z60u-aurora --preview
"""
import argparse
import os
import shutil
import subprocess
import sys
import zipfile

from PIL import Image, ImageEnhance

HERE = os.path.dirname(os.path.abspath(__file__))


def frames(d):
    return sorted(f for f in os.listdir(d) if f.lower().endswith(('.jpg', '.jpeg', '.png', '.webp')))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--dir', default=os.path.join(HERE, '..', 'phone-z60u-aurora'))
    ap.add_argument('--zip', default=None)
    ap.add_argument('--width', type=int, default=1116)
    ap.add_argument('--height', type=int, default=2480)
    ap.add_argument('--fps', type=int, default=30)
    ap.add_argument('--fade', type=int, default=30, help='exit fade frames (1s at 30fps)')
    ap.add_argument('--preview', action='store_true')
    args = ap.parse_args()

    root = os.path.abspath(args.dir)
    p0, p1 = os.path.join(root, 'part0'), os.path.join(root, 'part1')
    f0, f1 = frames(p0), frames(p1)
    if not f0 or not f1:
        sys.exit('missing frames: part0=%d part1=%d' % (len(f0), len(f1)))
    if len(f1) != 180:
        print('WARN: part1 has %d frames (expected 180 for a 6s loop)' % len(f1))

    zip_path = args.zip or os.path.join(root, 'bootanimation.zip')
    desc = '%d %d %d\n' % (args.width, args.height, args.fps)
    desc += 'p 1 0 part0\n'
    desc += 'f 0 0 part1 %d\n' % args.fade

    with zipfile.ZipFile(zip_path, 'w', zipfile.ZIP_STORED) as z:
        z.writestr('desc.txt', desc)
        for part, files in (('part0', f0), ('part1', f1)):
            for f in files:
                z.write(os.path.join(root, part, f), '%s/%s' % (part, f))

    print(desc.strip())
    print('zip: %s (%.1f MB, %d frames)' % (zip_path, os.path.getsize(zip_path) / 1048576.0, len(f0) + len(f1)))

    if args.preview:
        make_preview(root, f0, f1, args.fps, args.fade)


def make_preview(root, f0, f1, fps, fade):
    ffmpeg = shutil.which('ffmpeg')
    if not ffmpeg:
        print('ffmpeg not found, skip preview')
        return
    seq = os.path.join(root, 'preview_seq')
    shutil.rmtree(seq, ignore_errors=True)
    os.makedirs(seq)
    n = 0

    def put(src):
        nonlocal n
        shutil.copyfile(src, os.path.join(seq, '%05d.jpg' % n))
        n += 1

    for f in f0:
        put(os.path.join(root, 'part0', f))
    for f in f1:
        put(os.path.join(root, 'part1', f))
    # exit fade: start from part1[0] and dim to black over `fade` frames
    base = Image.open(os.path.join(root, 'part1', f1[0])).convert('RGB')
    for i in range(fade):
        ImageEnhance.Brightness(base).enhance(1.0 - i / float(fade)).save(
            os.path.join(seq, '%05d.jpg' % n), quality=90)
        n += 1

    mp4 = os.path.join(root, 'preview.mp4')
    subprocess.run([ffmpeg, '-y', '-loglevel', 'error', '-framerate', str(fps),
                    '-i', os.path.join(seq, '%05d.jpg'),
                    '-c:v', 'libx264', '-crf', '20', '-preset', 'medium',
                    '-pix_fmt', 'yuv420p', '-profile:v', 'main',
                    '-movflags', '+faststart', mp4], check=True)
    shutil.rmtree(seq, ignore_errors=True)
    print('preview: %s (%.1f MB)' % (mp4, os.path.getsize(mp4) / 1048576.0))


if __name__ == '__main__':
    main()
