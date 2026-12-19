#!/system/bin/sh
# Late-start service: prepare runtime dirs for Zesty Capture
MODDIR=${0%/*}
RUNTIME=/data/local/tmp/zesty_capture
mkdir -p "$RUNTIME"
chmod 755 "$RUNTIME"
[ -p "$RUNTIME/events.fifo" ] || mkfifo "$RUNTIME/events.fifo"
chmod 666 "$RUNTIME/events.fifo"
# ensure binary is executable
[ -f "$MODDIR/system/bin/zesty_proxy" ] && chmod 755 "$MODDIR/system/bin/zesty_proxy"
