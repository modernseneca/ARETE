#!/usr/bin/env python3
"""Fetch the exact CC0 museum STL published by Wikimedia, verify its SHA-1, and bundle it."""
import hashlib, pathlib, urllib.request, sys
URL='https://upload.wikimedia.org/wikipedia/commons/d/d1/MSR-Marc_Aur%C3%A8le-Ra61b.stl'
SHA1='4d5439e24fc8e32afea0cb8bc53618a405976f10'
SIZE=24_496_084
DEST=pathlib.Path(__file__).resolve().parents[1]/'app/src/main/assets/marcus.stl'
try:
    request=urllib.request.Request(URL,headers={'User-Agent':'AreteOpenSource/0.2 (https://commons.wikimedia.org/wiki/File:MSR-Marc_Aur%C3%A8le-Ra61b.stl)'})
    with urllib.request.urlopen(request,timeout=60) as response:
        data=response.read(SIZE+1)
    if len(data)!=SIZE or hashlib.sha1(data).hexdigest()!=SHA1: raise ValueError('Museum file does not match the published checksum and size.')
    DEST.write_bytes(data)
    print('Verified CC0 museum scan saved:', DEST)
except Exception as exc:
    print('Museum scan not downloaded:',exc,file=sys.stderr)
    sys.exit(1)
