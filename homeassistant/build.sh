#!/bin/bash
# Builds dist/HomeAssistant.jar (only the JAR goes onto the phone; URL and key are in its manifest).
cd "$(dirname "$0")"
source ../tools/common.sh
build_app HomeAssistant HA "" ""
