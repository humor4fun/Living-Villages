import test from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
test('Clearing native restart runner rejects generic failures and mismatched prefixes without starting Java',()=>{
 const result=spawnSync('python3',['-B','-m','unittest','discover','-s','tools/java/tests','-p','test_clearing_restart.py'],{encoding:'utf8',timeout:15000});
 assert.equal(result.status,0,result.stdout+result.stderr);
 assert.match(result.stderr,/Ran 8 tests/);
});
