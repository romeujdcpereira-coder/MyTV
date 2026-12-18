#!/usr/bin/env bash
# Fabrique un ffmpeg minuscule et autonome pour la TV LG (musl, sans dépendances).
# Juste ce qu'il faut : lire un film par http, recopier l'image, convertir le son en Dolby Digital, sortir du MPEG-TS.
# usage : build-ffmpeg.sh <source ffmpeg> <arm|aarch64> <fichier de sortie>
set -euo pipefail
SRC=$1; ARCH=$2; OUT=$3
case $ARCH in x86_64) T=x86_64-linux-musl; A=x86_64; X='';; arm) T=arm-linux-musleabihf; A=arm; X='-mcpu=cortex_a7 -mfpu=neon -mfloat-abi=hard';; aarch64) T=aarch64-linux-musl; A=aarch64; X='';; esac
W=$(mktemp -d); mkdir -p "$W/cc"
for t in cc ar ranlib nm strip; do
  case $t in cc) c="cc -target $T";; strip) c="objcopy --strip-all";; *) c=$t;; esac
  printf '#!/bin/sh\nexec python3 -m ziglang %s "$@"\n' "$c" > "$W/cc/$t"; chmod +x "$W/cc/$t"
done
cd "$W" && "$SRC/configure" --enable-cross-compile --arch=$A --target-os=linux \
  --cc="$W/cc/cc" --ar="$W/cc/ar" --ranlib="$W/cc/ranlib" --nm="$W/cc/nm" --strip="$W/cc/strip" \
  --extra-cflags="-O2 $X" --extra-ldflags="-static -s" \
  --disable-everything --disable-autodetect --disable-doc --disable-debug --disable-ffplay --disable-ffprobe --disable-stripping --disable-x86asm \
  --enable-small --enable-network --enable-protocol=http,tcp,pipe,file \
  --enable-demuxer=matroska,mov,avi,mpegts,flv,aac,ac3,eac3,dts,truehd \
  --enable-muxer=mpegts,hls \
  --enable-parser=h264,hevc,aac,ac3,dca,mlp,mpegaudio,mpeg4video,av1,vp9,opus,vorbis,flac \
  --enable-decoder=dca,truehd,mlp,aac,ac3,eac3,mp3,mp2,flac,opus,vorbis,pcm_s16le,pcm_s24le,pcm_s32le,pcm_s16be,pcm_s24be \
  --enable-encoder=ac3,ac3_fixed \
  --enable-bsf=h264_mp4toannexb,hevc_mp4toannexb,aac_adtstoasc,extract_extradata \
  --enable-filter=aresample,aformat,anull,null,format \
  --enable-swresample
make -j"$(nproc)" ffmpeg_g >/dev/null 2>&1 || make ffmpeg_g 2>&1 | tail -20
cp ffmpeg_g "$OUT"; ls -l "$OUT"
