#!/bin/bash
# Builds dist/SchnellWeg.jar (URL and key in its manifest) + an optional plain .jad without secrets.
# Plain MIDP 2.0, no extra APIs.
cd "$(dirname "$0")"
source ../tools/common.sh
build_app SchnellWeg SW "" "MIDlet-Permissions: javax.microedition.io.Connector.http"
