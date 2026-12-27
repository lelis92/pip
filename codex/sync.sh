#!/bin/sh
# Copies what Pip shares with the Hermes add-on. Change those files there, never here.
cd "$(dirname "$0")" && for f in seal signed relay store soul cards naming proactive bells doing hands pictures plainly; do cp "../addon/$f.py" pip_codex/; done && cp ../addon/icons.json ../addon/THIRD_PARTY.md pip_codex/
