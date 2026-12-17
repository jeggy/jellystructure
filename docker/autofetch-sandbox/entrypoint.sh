#!/bin/bash
# DEB-8874 -- the relay (127.0.0.1:3128) runs beside the exec daemon; either one dying takes the container down, and `restart:` brings both back.
set -u
python3 /opt/sandbox/relay.py &
relay=$!
python3 /opt/sandbox/sandboxd.py &
daemon=$!
trap 'kill $relay $daemon 2>/dev/null' TERM INT
wait -n $relay $daemon
status=$?
kill $relay $daemon 2>/dev/null
exit $status
