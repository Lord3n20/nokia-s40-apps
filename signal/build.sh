#!/bin/bash
# Builds dist/Signal.jar (URL and key in its manifest) + an optional plain .jad without secrets.
# Also needs JSR-75 (files), JSR-135 (camera) and the Nokia UI API (lights, vibration).
cd "$(dirname "$0")"
source ../tools/common.sh
build_app Signal SG ":$L/microemu-jsr-75.jar:$L/microemu-jsr-135.jar:$L/microemu-nokiaui.jar" \
"MIDlet-Permissions: javax.microedition.io.Connector.http, javax.microedition.io.Connector.file.read, javax.microedition.media.control.VideoControl.getSnapshot
MIDlet-Permissions-Opt: javax.microedition.io.PushRegistry"
