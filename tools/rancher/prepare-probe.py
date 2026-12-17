#!/usr/bin/env python3
"""Retired private preparer. Refuses before runtime reads; old evidence is preserved."""
import argparse
import json
from pathlib import Path

def prepare(root,engine,out,mode,vanilla_cow=None):
    root=root.resolve();engine=engine.resolve();out=out.resolve()
    if mode not in ['shear','eggs','dispenser-milk','dispenser-feed','native-custody','component-feed']:raise ValueError('Unknown probe mode')
    if out.exists():raise ValueError('Use a new exclusive attempt directory; existing receipts are immutable')
    if not out.is_relative_to(root/'.build-cache/issue50'):raise ValueError('Output must be inside this worker issue50 evidence directory')
    raise ValueError('Retired private wrapper: use tools/rancher/harness manifests with tools/bedrock/runner.py after separate manager preparation/execution grants; no runtime input was read')

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--engine',type=Path,required=True);parser.add_argument('--out',type=Path,required=True);parser.add_argument('--mode',choices=['shear','eggs','dispenser-milk','dispenser-feed','native-custody','component-feed'],required=True);parser.add_argument('--vanilla-cow',type=Path);args=parser.parse_args()
    print(json.dumps(prepare(Path.cwd(),args.engine,args.out,args.mode,args.vanilla_cow),indent=2))
if __name__=='__main__':main()
