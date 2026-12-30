import importlib.util
from pathlib import Path
import tempfile
import unittest

SPEC=importlib.util.spec_from_file_location('rancher_javac_prepare',Path(__file__).resolve().parents[1]/'prepare-javac-plan.py')
PREPARE=importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PREPARE)

class CompileProposalRefusals(unittest.TestCase):
    def test_existing_receipts_are_never_rewritten(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);out=root/'.build-cache/issue50/attempt';out.mkdir(parents=True);receipt=out/'result';receipt.write_text('actual terminal exit1')
            with self.assertRaisesRegex(ValueError,'exclusive proposal'):PREPARE.prepare(root,root/'unused',out)
            self.assertEqual(receipt.read_text(),'actual terminal exit1')
    def test_parent_link_cannot_escape_owned_evidence(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp);evidence=root/'.build-cache/issue50';evidence.mkdir(parents=True);outside=root/'outside';outside.mkdir();(evidence/'link').symlink_to(outside,target_is_directory=True)
            with self.assertRaisesRegex(ValueError,'inside owned'):PREPARE.prepare(root,root/'unused',evidence/'link/attempt')
            self.assertFalse((outside/'attempt').exists())

if __name__=='__main__':unittest.main()
