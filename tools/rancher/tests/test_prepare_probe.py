import importlib.util
from pathlib import Path
import tempfile
import unittest

SPEC=importlib.util.spec_from_file_location('rancher_probe_prepare',Path(__file__).resolve().parents[1]/'prepare-probe.py')
PREPARE=importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PREPARE)

class ProbePreparationRefusals(unittest.TestCase):
    def test_never_rewrites_an_existing_attempt_or_receipt(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);out=root/'.build-cache/issue50/attempt';out.mkdir(parents=True);receipt=out/'receipt.json';receipt.write_text('original terminal receipt')
            with self.assertRaisesRegex(ValueError,'exclusive attempt'):PREPARE.prepare(root,root/'engine',out,'shear')
            self.assertEqual(receipt.read_text(),'original terminal receipt')
    def test_never_writes_outside_owned_evidence(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp)
            with self.assertRaisesRegex(ValueError,'inside this worker'):PREPARE.prepare(root,root/'engine',root/'elsewhere','shear')
            self.assertFalse((root/'elsewhere').exists())
    def test_wrong_binary_refuses_before_world_or_source_is_staged(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);engine=root/'engine';engine.mkdir();(engine/'bedrock_server').write_bytes(b'not the qualified engine');out=root/'.build-cache/issue50/attempt'
            with self.assertRaisesRegex(ValueError,'Unexpected BDS'):PREPARE.prepare(root,engine,out,'eggs')
            self.assertFalse(out.exists())

if __name__=='__main__':unittest.main()
