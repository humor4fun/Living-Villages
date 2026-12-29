"""Focused source/schema/parser tests. No engine, SDK, provider import or fake native receipts."""
import copy
import json
from pathlib import Path
import struct
import posixpath
import re
import subprocess
import sys
import unittest
import tempfile
from types import SimpleNamespace
from unittest.mock import Mock
from unittest.mock import patch
from tools.bedrock.probe import load_probe
from tools.bedrock.runner import PROJECT
from tools.bedrock.tailor_manifests import manifests, ROUTE
from tools.bedrock.tailor_nbt import Reader, Tag, inspect_bytes, COLORS, finish_inspection, inspect_lifecycle_bytes, LIFECYCLE_NAMES
from tools.bedrock.protocol import EvidenceError


def source_imports(text):
    # Read import declarations/expressions, not ordinary keys such as the
    # Explorer report's ['from','to','state']. Preserve multiline declarations.
    return [name for _,name in re.findall(
        r"(?:^\s*import\s+(?:[^;\"']*?\bfrom\s*)?|import\s*\(\s*)(['\"])([^'\"\n]+)\1",
        text,re.MULTILINE)]


def encoded(tag):
    kind,value=tag.kind,tag.value
    if kind in (1,2,3,4):return struct.pack('<'+{1:'b',2:'h',3:'i',4:'q'}[kind],value)
    if kind in (5,6):return value
    if kind==8:
        data=value.encode();return struct.pack('<H',len(data))+data
    if kind==9:return bytes([tag.element_kind])+struct.pack('<i',len(value))+b''.join(encoded(item) for item in value)
    if kind==10:return b''.join(bytes([child.kind])+encoded(Tag(8,key))+encoded(child) for key,child in value.items())+b'\0'
    raise AssertionError('fixture tag type not supported')

def native_fixture():
    # Synthetic typed-NBT format fixture only. It never creates engine evidence,
    # and uses an arbitrary inner storage key to avoid inventing a native getter.
    items=[]
    for index,color in enumerate(COLORS):
        for kind in ('bed','banner'):
            for pattern in (('plain',) if kind=='bed' else ('plain','white_cross','black_border')):
                data={'Name':Tag(8,'minecraft:'+kind),'Count':Tag(1,1),'Damage':Tag(2,index if kind=='bed' else 15-index)}
                if kind=='banner':data['tag']=Tag(10,{'Type':Tag(3,0),'Patterns':Tag(9,() if pattern=='plain' else (Tag(10,{'Pattern':Tag(8,'cr' if pattern=='white_cross' else 'bo'),'Color':Tag(3,15 if pattern=='white_cross' else 0)}),))})
                outer=Tag(10,{'Name':Tag(8,'living_villages:tailor_carrier'),'Count':Tag(1,1),'tag':Tag(10,{'display':Tag(10,{'Name':Tag(8,f'fixture:{kind}:{color}:{pattern}')}),'test_storage_field_not_a_native_API_claim':Tag(9,(Tag(10,data),))})})
                items.append(outer)
    root=Tag(10,{'structure':Tag(10,{'palette':Tag(10,{'default':Tag(10,{'block_position_data':Tag(10,{'0':Tag(10,{'block_entity_data':Tag(10,{'Items':Tag(9,tuple(items))})})})})})})})
    return root,items

def raw(root):return b'\x0a\0\0'+encoded(root)

class TailorSchemaTests(unittest.TestCase):
    def test_production_script_limit_rejects_a_131st_file(self):
        name, spec = next(iter(manifests().items()))
        self.assertEqual(len(spec['files']), 130)
        oversized = dict(spec, files=spec['files'] + [spec['files'][0]])
        with patch('tools.bedrock.probe.structured_payload', return_value=oversized):
            with self.assertRaisesRegex(EvidenceError, 'finite explicit script/data closure required'):
                load_probe(PROJECT, 'tools/bedrock/' + name)

    def test_actual_tracked_v2_manifests_pin_complete_production_bytes_and_preserve_case_ids(self):
        expected=manifests()
        for name,wanted in expected.items():
            spec,closure=load_probe(PROJECT,'tools/bedrock/'+name)
            self.assertEqual(spec,wanted);self.assertEqual(len(closure),130)
            script_paths={row['path'] for row in spec['files']}
            self.assertIn('tests/native/loaded-blocks.js',script_paths)
            self.assertIn('packs/living_villages_bp/scripts/block-support.js',script_paths)
            for module in ['clerk','clerk-copy','clerk-events','clerk-ledger','clerk-reports','clerk-runtime','clerk-sources']:
                self.assertIn('packs/living_villages_bp/scripts/'+module+'.js',script_paths)
            targets={row['target'] for row in spec['files']}
            for module in ['moat-claims','moat-commission','moat-controls','moat-journal','moat-native-custody','moat-native-payments','moat-requests','moat-runtime','moat-vessels']:
                path='packs/living_villages_bp/scripts/'+module+'.js'
                self.assertIn(path,script_paths)
                row=next(row for row in spec['files'] if row['path']==path)
                self.assertEqual(row['target'],path)
                for imported in source_imports((PROJECT/path).read_text()):
                    if imported.startswith('.'):
                        self.assertIn(posixpath.normpath(posixpath.join(posixpath.dirname(row['target']),imported)),targets,(path,imported))
                    else:self.assertEqual(imported,'@minecraft/server')
            self.assertEqual(len(spec['pack_files']),346)
            self.assertTrue(any(r['path'].endswith('items/tailor_carrier.json') for r in spec['pack_files']))
            self.assertTrue(any('/loot_tables/tailor/banner/' in r['path'] for r in spec['pack_files']))
            self.assertTrue(any(r['path'].endswith('entities/resident.json') for r in spec['pack_files']))
        self.assertEqual(expected['tailor-delivery.json']['cases'],ROUTE)
        self.assertEqual(len(expected['tailor-restart.json']['restart_cases']),2)
        self.assertEqual(expected['tailor-restart.json']['native_inspection']['structures'],['living_villages:'+name for name in LIFECYCLE_NAMES])
        self.assertIsNotNone(expected['tailor-components.json']['native_inspection'])
    def test_complete_native_fixtures_include_rancher_imports_and_internal_carrier_definitions(self):
        scripts={'packs/living_villages_bp/scripts/rancher.js','packs/living_villages_bp/scripts/rancher-policy.js'}
        entities={'packs/living_villages_bp/entities/rancher_custody.json','packs/living_villages_rp/entity/rancher_custody.entity.json'}
        for name in manifests():
            spec,closure=load_probe(PROJECT,'tools/bedrock/'+name)
            self.assertTrue(scripts.issubset({r['path'] for r in spec['files']}))
            self.assertTrue(entities.issubset({r['path'] for r in spec['pack_files']}))
            body=(PROJECT/'packs/living_villages_bp/scripts/workforce-runtime.js').read_text()
            self.assertIn('./rancher.js',source_imports(body))
            for row in spec['files']:
                if row['path'] in scripts:
                    targets={r['target'] for r in spec['files']}
                    for imported in source_imports((PROJECT/row['path']).read_text()):
                        if imported.startswith('.'):
                            self.assertIn(posixpath.normpath(posixpath.join(posixpath.dirname(row['target']),imported)),targets)

    def test_actual_tracked_clerk_manifest_pins_current_native_copy_closure(self):
        spec,closure=load_probe(PROJECT,'tools/bedrock/clerk-copy.json')
        self.assertEqual(spec['cases'],['clerk_native_book_bundle_recovery'])
        self.assertEqual(spec['api'],'2.9.0');self.assertEqual(len(closure),8)
        targets={row['target'] for row in spec['files']}
        self.assertIn('production/clerk-copy.js',targets);self.assertIn('production/worker-stores.js',targets)
        self.assertIn('clerk-probe-owner.js',targets);self.assertIn('clerk-probe-stage.js',targets)
        for row in spec['files']:
            for imported in source_imports((PROJECT/row['path']).read_text()):
                if imported.startswith('.'):
                    self.assertIn(posixpath.normpath(posixpath.join(posixpath.dirname(row['target']),imported)),targets)
                else:self.assertEqual(imported,'@minecraft/server')

    def test_declared_production_imports_resolve_inside_the_real_source_closure(self):
        spec=manifests()['tailor-delivery.json'];targets={r['target'] for r in spec['files']}
        for row in spec['files']:
            text=(PROJECT/row['path']).read_text()
            for imported in source_imports(text):
                if imported.startswith('.'):
                    resolved=posixpath.normpath(posixpath.join(posixpath.dirname(row['target']),imported))
                    self.assertIn(resolved,targets,(row['path'],imported))
        # Parse source only: this does not import @minecraft/server or run BDS.
        for row in spec['files']:
            if row['path'].startswith('tests/native/'):
                result=subprocess.run(['node','--check',str(PROJECT/row['path'])],capture_output=True,text=True,timeout=10)
                self.assertEqual(result.returncode,0,result.stderr)

    def test_native_entries_reach_only_the_declared_stable_server_module(self):
        for spec in manifests().values():
            files={row['target']:PROJECT/row['path'] for row in spec['files']};pending=[spec['entry']];seen=set();external=set()
            while pending:
                target=pending.pop()
                if target in seen:continue
                seen.add(target);text=files[target].read_text()
                for name in source_imports(text):
                    if name.startswith('.'):pending.append(posixpath.normpath(posixpath.join(posixpath.dirname(target),name)))
                    else:external.add(name)
            self.assertEqual(external,{'@minecraft/server'})
            self.assertIn('packs/living_villages_bp/scripts/workforce-runtime.js',seen)
            self.assertNotIn('packs/living_villages_bp/scripts/main.js',seen)

    def test_v1_remains_exact_and_extra_fields_still_fail(self):
        original,_=load_probe(PROJECT,'tools/bedrock/restart.json');self.assertEqual(original['schema'],1)
        bad=copy.deepcopy(original);bad['pack_files']=[]
        with patch('tools.bedrock.probe.structured_payload',return_value=bad),self.assertRaises(EvidenceError):load_probe(PROJECT,'tools/bedrock/restart.json')
    def test_v2_rejects_unpinned_pack_paths_duplicate_targets_and_inspection_drift(self):
        original=manifests()['tailor-components.json']
        edits=[lambda s:s['pack_files'][0].update(target='behavior/../escape'),lambda s:s['pack_files'][0].update(target='behavior/manifest.json'),lambda s:s['pack_files'][0].update(sha256='0'*64),lambda s:s['pack_files'].append(s['pack_files'][0]),lambda s:s['native_inspection'].update(sha256='0'*64),lambda s:s['native_inspection'].update(tool='arbitrary.py'),lambda s:s['native_inspection'].update(structures=['unrelated:world'])]
        for edit in edits:
            with self.subTest(edit=edit):
                bad=copy.deepcopy(original);edit(bad)
                with patch('tools.bedrock.probe.structured_payload',return_value=bad),self.assertRaises(EvidenceError):load_probe(PROJECT,'tools/bedrock/tailor-components.json')

class TypedNativeNBTTests(unittest.TestCase):
    def test_parser_and_independent_color_layer_matrix_on_synthetic_nbt_not_engine_evidence(self):
        root,_=native_fixture();data=raw(root);self.assertEqual(Reader(data).root(),root)
        report=inspect_bytes(data,'fixture');self.assertEqual((report['beds'],report['banners']),(16,48))
    def test_wrong_native_color_cross_border_layer_or_count_cannot_pass(self):
        for field,value in [('Damage',Tag(2,99)),('Count',Tag(1,2))]:
            root,items=native_fixture();item=items[0].value['tag'].value['test_storage_field_not_a_native_API_claim'].value[0];item.value[field]=value
            with self.assertRaises(EvidenceError):inspect_bytes(raw(root),'fixture')
        root,items=native_fixture();banner=items[2].value['tag'].value['test_storage_field_not_a_native_API_claim'].value[0];banner.value['tag'].value['Patterns']=Tag(9,(Tag(10,{'Pattern':Tag(8,'bo'),'Color':Tag(3,0)}),))
        with self.assertRaises(EvidenceError):inspect_bytes(raw(root),'fixture')
    def test_missing_duplicate_unexpected_and_lore_only_payloads_are_not_native_proof(self):
        root,items=native_fixture();position=root.value['structure'].value['palette'].value['default'].value['block_position_data'].value['0'].value['block_entity_data'].value
        for changed in (items[:-1],items+[items[0]],[]):
            position['Items']=Tag(9,tuple(changed))
            with self.assertRaises(EvidenceError):inspect_bytes(raw(root),'fixture')
        root,items=native_fixture();items[0].value['tag'].value.pop('test_storage_field_not_a_native_API_claim');items[0].value['tag'].value['Lore']=Tag(9,(Tag(8,'white bed, perfect color'),))
        with self.assertRaises(EvidenceError):inspect_bytes(raw(root),'fixture')
    def test_typed_native_lifecycle_comparison_retains_all_unknown_payload_fields(self):
        _,items=native_fixture();carrier=copy.deepcopy(items[47]);carrier.value['tag'].value['display'].value['Name']=Tag(8,'Native route owner');carrier.value['tag'].value['foreign:opaque']=Tag(10,{'unknown':Tag(4,987654321)})
        def structure(item,slot):
            item=copy.deepcopy(item);item.value['Slot']=Tag(1,slot)
            return raw(Tag(10,{'structure':Tag(10,{'entities':Tag(9,(Tag(10,{'actual_native_inventory':Tag(9,(item,))}),))})}))
        blobs={name:structure(carrier,index) for index,name in enumerate(LIFECYCLE_NAMES)}
        report=inspect_lifecycle_bytes(blobs);self.assertTrue(report['typed_native_restart_metadata_equal']);self.assertTrue(report['typed_native_death_metadata_equal'])
        changed=copy.deepcopy(carrier);changed.value['tag'].value['foreign:opaque']=Tag(10,{'unknown':Tag(4,0)});blobs['tailor_death_after']=structure(changed,4)
        with self.assertRaises(EvidenceError):inspect_lifecycle_bytes(blobs)
        for name in LIFECYCLE_NAMES:
            incomplete={n:data for n,data in blobs.items() if n!=name}
            with self.assertRaises(EvidenceError):inspect_lifecycle_bytes(incomplete)

    def test_unknown_native_float_bits_do_not_collapse_nan_payloads_or_signed_zero(self):
        values=[bytes.fromhex(value) for value in ['00000000','00000080','0100c07f','0200c07f']]
        parsed=[]
        for value in values:
            tree=Tag(10,{'opaque':Tag(5,value)});parsed.append(Reader(raw(tree)).root())
            self.assertEqual(parsed[-1],tree)
        self.assertEqual(len({node.value['opaque'] for node in parsed}),4)

    def test_unknown_empty_native_list_types_are_not_merged(self):
        parsed=[]
        for element in (0,1,10):
            tree=Tag(10,{'opaque':Tag(9,(),element)});decoded=Reader(raw(tree)).root();self.assertEqual(decoded,tree);parsed.append(decoded.value['opaque'])
        self.assertEqual(len(set(parsed)),3)

    def test_truncation_trailing_bytes_duplicates_unknown_types_and_oversize_fail_closed(self):
        root,_=native_fixture();data=raw(root)
        for bad in (data[:-1],data+b'\0',b'\x0a\0\0\xff\0\0',b'\x0a\0\0'+b'\x01\x01\0x\x01'*2+b'\0',b'x'*(8*1024*1024+1)):
            with self.assertRaises((EvidenceError,UnicodeError)):Reader(bad).root()

class IndependentClosingGuardsTests(unittest.TestCase):
    def test_source_schema_parser_does_not_import_optional_native_database_provider(self):
        self.assertNotIn('leveldb',sys.modules)
        root,_=native_fixture();inspect_bytes(raw(root),'fixture')
        self.assertNotIn('leveldb',sys.modules)

    def test_source_drift_is_an_independent_closing_failure(self):
        with tempfile.TemporaryDirectory() as folder:
            output=Path(folder)
            with patch('tools.bedrock.tailor_nbt.verify') as runtime,patch('tools.bedrock.tailor_nbt.source_binding',return_value={'head':'changed'}),patch('tools.bedrock.tailor_nbt.world_identity',return_value={}) as identity,patch('tools.bedrock.tailor_nbt.inventory',return_value=[]):
                with self.assertRaises(EvidenceError):finish_inspection(None,{},output,[],{},output,{'head':'frozen'})
                runtime.assert_called_once();identity.assert_called_once()
            guards=json.loads((output/'postguards.json').read_text())
            self.assertFalse(guards['guards']['source_unchanged']);self.assertTrue(guards['guards']['original_closed_world_unchanged'])

    def test_close_failure_does_not_skip_runtime_or_original_world_guards(self):
        # A parser lifecycle unit fixture, not a native result/qualification receipt.
        with tempfile.TemporaryDirectory() as folder:
            output=Path(folder);store=SimpleNamespace(close=Mock(side_effect=OSError('close fault')))
            with patch('tools.bedrock.tailor_nbt.verify',side_effect=ValueError('runtime drift')) as runtime,patch('tools.bedrock.tailor_nbt.world_identity',return_value={}) as identity,patch('tools.bedrock.tailor_nbt.inventory',return_value=[]) as world:
                with self.assertRaises(EvidenceError):finish_inspection(store,{},output,[],{},output)
                runtime.assert_called_once();identity.assert_called_once();world.assert_called_once()
            guards=json.loads((output/'postguards.json').read_text())
            self.assertFalse(guards['guards']['owned_reader_close']);self.assertFalse(guards['guards']['approved_reader_unchanged']);self.assertTrue(guards['guards']['original_closed_world_unchanged']);self.assertEqual(len(guards['errors']),2)

if __name__=='__main__':unittest.main()
