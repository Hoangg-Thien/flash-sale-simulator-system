#!/usr/bin/env bash
# usage: threads.sh <container>  -> "name utime+stime(ticks)" per thread of PID 1's JVM
docker exec "$1" sh -c 'for t in /proc/1/task/*; do n=$(cat $t/comm); s=$(cat $t/stat); s=${s##*) }; set -- $s; echo "$n|$(( ${12} + ${13} ))"; done'
