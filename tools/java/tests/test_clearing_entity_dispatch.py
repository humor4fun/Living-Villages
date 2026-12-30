"""Focused Java dispatch/source guards, NOT SDK compilation or native execution."""
import importlib.util
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[3]
SOURCE = ROOT / 'java/src/main/java/com/humor4fun/livingvillages/RouteEntityIO.java'
spec = importlib.util.spec_from_file_location('entity_dispatch_views', ROOT / 'tools/java/verify-required-cases.py')
views = importlib.util.module_from_spec(spec)
spec.loader.exec_module(views)


def block(code, start):
    depth = 1
    for end in range(start + 1, len(code)):
        depth += (code[end] == '{') - (code[end] == '}')
        if not depth:
            return code[start + 1:end], end
    raise AssertionError('Unclosed Java body')


def methods(source):
    code, _ = views.java_views(source)
    result = {}
    for match in re.finditer(r'static\s+(?:NbtCompound|void)\s+(persistEntity|persistPhysical|persist|admitItem|writeSnapshot|persistAbsent|admitPantry)\s*'
                             r'\(([^)]*)\)\s*throws\s+IOException\s*\{', code):
        params = match[2].split(',')
        body, _ = block(code, match.end() - 1)
        result[match[1], len(params)] = (params, body)
    return code, result


def arguments(code, name):
    match = re.search(r'\breturn\s+' + name + r'\s*\(', code)
    if not match:
        raise AssertionError('Missing dispatch ' + name)
    start = match.end(); depth = 0; args = []
    for end in range(start, len(code)):
        char = code[end]
        if char == ')' and not depth:
            args.append(code[start:end].strip()); return args
        if char == ',' and not depth:
            args.append(code[start:end].strip()); start = end + 1
        else:
            depth += (char in '({[') - (char in ')}]')
    raise AssertionError('Unclosed dispatch arguments')


class EntityDispatchTests(unittest.TestCase):
    def setUp(self):
        self.source = SOURCE.read_text()
        self.code, self.methods = methods(self.source)

    def test_every_native_entity_dispatch_supplies_its_declared_proof_policy(self):
        params, core = self.methods['persistEntity', 5]
        self.assertRegex(params[-1], r'\bboolean\s+physical\b')
        self.assertEqual(arguments(self.methods['persist', 5][1], 'persistEntity'),
                         ['world', 'worker', 'hook', 'detached', 'physical'])
        item = arguments(self.methods['admitItem', 4][1], 'persistEntity')
        self.assertEqual(len(item), 5)
        self.assertEqual(item[:3], ['world', 'item', 'hook'])
        self.assertEqual(item[-1], 'false')
        self.assertIn('nbt.copyFrom(after)', re.sub(r'\s+', '', item[3]))

    def test_default_and_clearing_worker_overloads_keep_distinct_explicit_policies(self):
        for kind, name in [('WorkerEntity', 'worker'), ('Entity', 'anchor')]:
            self.assertRegex(self.code, r'persist\(ServerWorld world, ' + kind + ' ' + name
                             + r', CustodyJournal.IOHook hook\)\s*throws IOException\s*\{\s*return persist\(world, '
                             + name + r', hook, null\);')
        self.assertEqual(arguments(self.methods['persist', 3][1], 'persist'),
                         ['world', 'anchor', 'hook', 'null'])
        self.assertEqual(arguments(self.methods['persist', 4][1], 'persist'),
                         ['world', 'worker', 'hook', 'detached', 'false'])
        self.assertEqual(arguments(self.methods['persistPhysical', 4][1], 'persist'),
                         ['world', 'worker', 'hook', 'detached', 'true'])
        worker = self.methods['persist', 5][1]
        self.assertLess(worker.index('validate(world, worker)'), worker.index('persistEntity'))

    def test_force_read_cannot_disappear_or_escape_its_parameter_scope(self):
        params, core = self.methods['writeSnapshot', 5]
        self.assertRegex(params[-1], r'\bboolean\s+physical\b')
        entity = self.methods['persistEntity', 5][1]
        self.assertIn('writeSnapshot(world,pos,snapshot,hook,physical)', re.sub(r'\s+', '', entity))
        self.assertIn('return saved.getList', entity)
        guard = re.search(r'if\s*\(physical\)\s*\{', core)
        self.assertIsNotNone(guard)
        proof, end = block(core, guard.end() - 1)
        compact = re.sub(r'\s+', '', proof)
        self.assertIn('!GraveDisk.chunk(world,pos,true).equals(snapshot)', compact)
        self.assertIn('thrownewIOException(', compact)
        self.assertNotIn('GraveDisk.chunk', core[:guard.start()] + core[end + 1:])
        self.assertLess(end, core.index('return saved;'))
        self.assertNotIn('worker.getUuid()', core)
        self.assertIn('entity-region-force-read", false', self.source)
        self.assertIn('entity-region-force-read", true', self.source)
        self.assertIn('if (!saved.equals(snapshot))', self.source)

    def test_pantry_and_rancher_keep_generic_entity_dispatch_and_whole_image_removal(self):
        params, _ = self.methods['persist', 5]
        self.assertRegex(params[1], r'\bEntity\s+worker\b')
        pantry = self.methods['admitPantry', 6][1]
        self.assertIn('PantryCustody.RECEIPTS', pantry)
        self.assertIn('persist(world, worker, hook', pantry)
        self.assertEqual(arguments(self.methods['writeSnapshot', 4][1], 'writeSnapshot'),
                         ['world', 'pos', 'snapshot', 'hook', 'false'])
        absent = self.methods['persistAbsent', 4][1]
        self.assertIn('writeSnapshot(world,pos,snapshot,hook)', re.sub(r'\s+', '', absent))
        self.assertIn('saved.getList', absent)

    def test_moat_namespace_and_clearing_reservation_survive_shared_helper_extraction(self):
        native = (SOURCE.parent / 'NativeStoreCustody.java').read_text()
        self.assertRegex(native, r'creditImage\(world, at, snapshot, output.index\(\), item,\s*receiptId, key\(side\), r.getCompound\(side\)\)')
        self.assertIn('attachments.contains(attachment, 10)', native)
        custody = (SOURCE.parent / 'FactionCustody.java').read_text()
        body = custody[custody.index('public static boolean reserved(Inventory'):]
        self.assertLess(body.index('RancherService.locked(cart)'), body.index('ClearingRecovery.reserved'))
        self.assertLess(body.index('ClearingRecovery.reserved'), body.index('if(internal.get())return false'))
        moat = (SOURCE.parent / 'MoatWorld.java').read_text()
        edit = moat[moat.index('public static void externalWrite('):moat.index('public static boolean rejectFlow(')]
        self.assertIn('externalWrite(WorldChunk chunk, BlockPos at)', edit)
        self.assertIn('ledger(chunk)', edit)
        self.assertIn('setAttached(LEDGER,all)', edit)
        self.assertIn('Math.addExact(old.getLong("revision"),1)', edit)
        self.assertNotIn('getWorldChunk', edit)
        self.assertNotIn('cell(w,', edit)
        hostile = (SOURCE.parent / 'NativeHostileSites.java').read_text()
        callback = hostile[hostile.index('public static void removed('):hostile.index('static String savedBlock(')]
        self.assertIn('chunk.getBlockEntity(at)', callback)
        self.assertIn('setAttached(RECEIPTS,root)', callback)
        self.assertNotIn('getWorldChunk', callback)
        self.assertNotIn('receipts(w,', callback)
        recovery = (SOURCE.parent/'ClearingRecovery.java').read_text()
        self.assertIn('!all.contains(id,10)||!all.getCompound(id).equals(expected)', recovery)
        self.assertIn('publicReceipt(chunk,entry.getKey(),p)', recovery)
        supplied = recovery.split('private static boolean publicReceipt(net.minecraft.world.chunk.WorldChunk chunk',1)[1].split('/** Native serializer hook',1)[0]
        self.assertNotIn('getWorldChunk', supplied)
        self.assertIn('sourceReceipt(p.at,p.before,p.rewards):p.receipt', supplied)

        serializer = (SOURCE.parent/'mixin/ClearingChunkSerializerMixin.java').read_text()
        self.assertIn('@WrapMethod(method="serialize")', serializer)
        self.assertIn('var current=original.call(w,chunk)', serializer)
        self.assertLess(serializer.index('original.call(w,chunk)'), serializer.index('ClearingRecovery.project(w,live,current)'))
        for unsafe in ['@Inject', 'CallbackInfoReturnable', 'setReturnValue', 'current.remove(']:
            self.assertNotIn(unsafe, serializer)

        for file, call in [('MoatMutationMixin.java', 'MoatWorld.externalWrite'),
                           ('FactionChunkMutationMixin.java', 'NativeHostileSites.removed')]:
            mixin = (SOURCE.parent / 'mixin' / file).read_text()
            self.assertIn(call+'((WorldChunk)(Object)this,pos)', mixin)



if __name__ == '__main__':
    unittest.main()
