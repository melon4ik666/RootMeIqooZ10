#!/system/bin/sh
# RootMeIqooZ10 test build: collect diagnostic logs as root right after lpe.
# Invoked as: su -c 'sh /data/local/tmp/lpe/root_logs.sh <stage-dir>'
OUT="$1"
if [ -z "$OUT" ]; then
  echo "[rootlogs] missing output directory"
  exit 2
fi
PATH=/system/bin:/system/xbin:/vendor/bin:/product/bin:/apex/com.android.runtime/bin:$PATH
export PATH
umask 022
mkdir -p "$OUT/tombstones" 2>/dev/null || exit 3

say() { echo "[rootlogs] $*"; }

HAS_TIMEOUT=0
command -v timeout >/dev/null 2>&1 && HAS_TIMEOUT=1
cap_to() {
  secs="$1"; f="$OUT/$2"; shift 2
  if [ "$HAS_TIMEOUT" = "1" ]; then
    timeout "$secs" "$@" > "$f" 2>&1
  else
    "$@" > "$f" 2>&1
  fi
}

say "start $(date '+%Y-%m-%d %H:%M:%S') uid=$(id -u) enforce=$(getenforce 2>/dev/null) out=$OUT"

# 1. Kernel ring buffer first: 4 MB ring is overwritten quickly by the ADSP spam.
dmesg > "$OUT/dmesg.txt" 2> "$OUT/dmesg.err"
say "dmesg saved ($(wc -c < "$OUT/dmesg.txt" 2>/dev/null) bytes)"

cat /proc/sys/kernel/random/boot_id > "$OUT/boot_id.txt" 2>&1
date > "$OUT/date.txt" 2>&1
uptime > "$OUT/uptime.txt" 2>&1
id > "$OUT/id.txt" 2>&1
getenforce > "$OUT/getenforce.txt" 2>&1
uname -a > "$OUT/uname.txt" 2>&1
cat /proc/cmdline > "$OUT/kernel_cmdline.txt" 2>&1
cat /proc/version > "$OUT/kernel_version.txt" 2>&1
cat /proc/uptime > "$OUT/proc_uptime.txt" 2>&1
cat /proc/modules > "$OUT/proc_modules.txt" 2>&1
lsmod > "$OUT/lsmod.txt" 2>&1
cat /proc/sys/kernel/tainted > "$OUT/tainted.txt" 2>&1
cat /proc/sys/kernel/printk > "$OUT/printk.txt" 2>&1
cat /proc/sys/kernel/dmesg_restrict > "$OUT/dmesg_restrict.txt" 2>&1
cat /proc/meminfo > "$OUT/meminfo.txt" 2>&1
cat /proc/slabinfo > "$OUT/slabinfo.txt" 2>&1
cat /proc/interrupts > "$OUT/interrupts.txt" 2>&1
cat /proc/mounts > "$OUT/proc_mounts.txt" 2>&1
mount > "$OUT/mount.txt" 2>&1
getprop > "$OUT/getprop.txt" 2>&1
getprop | grep -iE 'audio|adsp|ssr|pal|vivo|ksu|kernelsu|boot' > "$OUT/getprop_audio_ksu_boot.txt" 2>&1
if ! ps -A -Z > "$OUT/ps.txt" 2>&1; then ps -efZ > "$OUT/ps.txt" 2>&1; fi
say "system state saved"

# 2. KernelSU, root modules, data/adb and the lpe working directory.
{
  echo "== /data/adb =="; ls -laZ /data/adb 2>&1
  echo; echo "== /data/adb/modules =="; ls -laZ /data/adb/modules 2>&1
  echo; echo "== /data/adb/ksu =="; ls -laZ /data/adb/ksu 2>&1
  echo; echo "== /data/local/tmp/lpe =="; ls -laZ /data/local/tmp/lpe 2>&1
  echo; echo "== /data/local/tmp/lpe/logs =="; ls -laZ /data/local/tmp/lpe/logs 2>&1
} > "$OUT/adb_ls.txt" 2>&1
{
  echo "== /data/adb/modules =="
  ls -la /data/adb/modules 2>&1
  for f in /data/adb/modules/*/module.prop; do
    [ -f "$f" ] || continue
    echo; echo "== $f =="; cat "$f" 2>&1
  done
  echo; echo "== /data/adb/ksu =="
  ls -laR /data/adb/ksu 2>&1
} > "$OUT/ksu_modules.txt" 2>&1
{
  for f in /data/adb/modules/*/post-fs-data.sh /data/adb/modules/*/service.sh \
           /data/adb/modules/*/action.sh /data/adb/modules/*/uninstall.sh \
           /data/adb/modules/*/disable /data/adb/modules/*/remove \
           /data/adb/modules/*/skip_mount; do
    [ -f "$f" ] || continue
    echo; echo "== $f =="; cat "$f" 2>&1
  done
} > "$OUT/ksu_module_scripts.txt" 2>&1
say "ksu/modules saved"

# 3. logcat snapshot of all buffers.
cap_to 45 logcat_all.txt logcat -b all -d -v threadtime
cap_to 20 logcat_crash.txt logcat -b crash -d -v threadtime
say "logcat saved ($(wc -c < "$OUT/logcat_all.txt" 2>/dev/null) bytes)"

# 4. Audio / camera / sensors state.
cap_to 15 dumpsys_audio.txt dumpsys audio
cap_to 15 dumpsys_audio_flinger.txt dumpsys media.audio_flinger
cap_to 15 dumpsys_audio_policy.txt dumpsys media.audio_policy
cap_to 15 dumpsys_media_camera.txt dumpsys media.camera
cap_to 15 dumpsys_sensorservice.txt dumpsys sensorservice
say "dumpsys saved"

# 5. Newest tombstones and listings of other crash stores.
ls -laZ /data/tombstones > "$OUT/tombstones_ls.txt" 2>&1
ls -t /data/tombstones/tombstone_* 2>/dev/null | head -40 | while IFS= read -r f; do
  [ -f "$f" ] && cp "$f" "$OUT/tombstones/" 2>/dev/null
done
say "tombstones copied: $(ls -1 "$OUT/tombstones" 2>/dev/null | wc -l)"
ls -la /data/anr /data/system/dropbox 2>&1 | head -100 > "$OUT/anr_dropbox_ls.txt" 2>&1

# 6. Second kernel snapshot at the end of collection for comparison.
dmesg > "$OUT/dmesg_after.txt" 2> "$OUT/dmesg_after.err"
chmod -R a+rX "$OUT" 2>/dev/null
say "done $(date '+%Y-%m-%d %H:%M:%S')"
exit 0
