#!/bin/sh
# The behaviour tests on the pinned plugin's HA, then the import smoke on the household's HA (see Dockerfile.test).
set -e
python -m pytest -q -p no:cacheprovider tests
/opt/household/bin/python smoke.py
