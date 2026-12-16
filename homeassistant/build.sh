#!/bin/bash
# Builds dist/HomeAssistant.jar (URL and key in its manifest) + an optional plain .jad without secrets.
cd "$(dirname "$0")"
source ../tools/common.sh
build_app HomeAssistant HA "" ""
