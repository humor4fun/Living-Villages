import test from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
test('Clearing native restart and partial-report guards reject unqualified evidence without starting Java',()=>{
 const result=spawnSync('python3',['-B','-m','unittest','discover','-s','tools/java/tests','-p','test_clearing_*.py'],{encoding:'utf8',timeout:15000});
 assert.equal(result.status,0,result.stdout+result.stderr);
 assert.match(result.stderr,/Ran 11 tests/);
});
