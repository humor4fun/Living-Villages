"""Offline profile/protocol checks only; no native engine or timer qualification."""
import copy
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from tools.bedrock import runner, supervisor
from tools.bedrock.native_directories import prepare_native_directories
from tools.bedrock.probe import load_probe
from tools.bedrock.profiles import NATURAL_EGG_STAGE, NATURAL_EGG_CASE, NATURAL_EGG_TICKS
from tools.bedrock.protocol import EvidenceError, Protocol


class NaturalEggProfileTests(unittest.TestCase):
    def test_standard_limits_remain_exact_and_independent(self):
        expected = dict(wall_seconds=90, overall_alarm_seconds=240, rss_kib=4194304,
                        cpus=2, log_bytes=2097152, stop_seconds=10, disk_bytes=134217728)
        for stage in ('smoke', 'feature', 'restart'):
            self.assertEqual(runner.runtime_limits(stage), expected)
        changed = runner.runtime_limits('feature'); changed['wall_seconds'] = 999
        self.assertEqual(runner.runtime_limits('feature'), expected)
        with self.assertRaises(EvidenceError): runner.runtime_limits('arbitrary-long')

    def test_natural_limits_change_only_the_two_declared_time_bounds(self):
        standard = runner.runtime_limits('feature'); natural = runner.runtime_limits(NATURAL_EGG_STAGE)
        self.assertEqual(natural['wall_seconds'], 660)
        self.assertEqual(natural['overall_alarm_seconds'], 900)
        self.assertEqual({k: v for k, v in natural.items() if k not in ('wall_seconds', 'overall_alarm_seconds')},
                         {k: v for k, v in standard.items() if k not in ('wall_seconds', 'overall_alarm_seconds')})

    def test_supervisor_admits_the_declared_natural_window_before_spawn(self):
        protocol = Protocol({'stage': NATURAL_EGG_STAGE}, '1.26.71.1', [NATURAL_EGG_CASE],
                            'initial', NATURAL_EGG_TICKS)
        with tempfile.TemporaryDirectory() as directory, patch.object(
                supervisor.subprocess, 'Popen', side_effect=OSError('spawn sentinel')) as spawn:
            prepare_native_directories(directory)
            with self.assertRaisesRegex(OSError, 'spawn sentinel'):
                supervisor.supervise(['bedrock_server'], directory, Path(directory)/'initial.log',
                                     protocol, 'scriptevent lv_probe:driver initial',
                                     runner.runtime_limits(NATURAL_EGG_STAGE))
            spawn.assert_called_once()

    def test_supervisor_rejects_borrowed_or_modified_natural_window_before_spawn(self):
        natural = Protocol({'stage': NATURAL_EGG_STAGE}, '1.26.71.1', [NATURAL_EGG_CASE],
                           'initial', NATURAL_EGG_TICKS)
        other = Protocol({'stage': 'feature'}, '1.26.71.1', ['other'], 'initial')
        limits = runner.runtime_limits(NATURAL_EGG_STAGE)
        invalid = [(other, limits, 'initial', False), (natural, limits, 'restart', False),
                   (natural, limits, 'initial', True)]
        for key, value in limits.items():
            invalid.append((natural, {**limits, key: value + 1}, 'initial', False))
        invalid.append((natural, {**limits, 'wall_seconds': 660.0}, 'initial', False))
        with tempfile.TemporaryDirectory() as directory, patch.object(supervisor.subprocess, 'Popen') as spawn:
            prepare_native_directories(directory)
            for protocol, bounds, phase, restart in invalid:
                with self.subTest(bounds=bounds, phase=phase, restart=restart), self.assertRaises(EvidenceError):
                    supervisor.supervise(['bedrock_server'], directory, Path(directory)/'initial.log',
                                         protocol, 'scriptevent lv_probe:driver ' + phase, bounds, restart)
            spawn.assert_not_called()

    def test_actual_manifest_pins_the_closed_two_file_profile(self):
        spec, closure = load_probe(runner.PROJECT, 'tools/rancher/harness/natural-egg.json')
        self.assertEqual(spec['stage'], NATURAL_EGG_STAGE)
        self.assertEqual(spec['cases'], [NATURAL_EGG_CASE])
        self.assertEqual(spec['max_ticks'], NATURAL_EGG_TICKS)
        self.assertEqual(spec['restart_cases'], [])
        self.assertEqual({(r['path'], r['target']) for r in closure}, {
            ('tools/rancher/harness/natural-egg.js', 'natural-egg.js'),
            ('tools/bedrock/templates/fixture-blocks.js', 'fixture-blocks.js')})

    def test_long_window_cannot_be_borrowed_by_other_profiles_or_closures(self):
        path = runner.PROJECT / 'tools/rancher/harness/natural-egg.json'
        original = json.loads(path.read_text())
        for stage in ('smoke', 'feature', 'restart'):
            bad = copy.deepcopy(original); bad['stage'] = stage
            with patch('tools.bedrock.probe.structured_payload', return_value=bad), self.assertRaises(EvidenceError):
                load_probe(runner.PROJECT, 'tools/rancher/harness/natural-egg.json')
        for change in [lambda s: s.update(max_ticks=6000), lambda s: s.update(max_ticks=12401),
                       lambda s: s.update(max_ticks=True), lambda s: s.update(cases=['other']),
                       lambda s: s.update(restart_cases=['restart']), lambda s: s.update(entry='fixture-blocks.js'),
                       lambda s: s.update(api='3.0.0'), lambda s: s.update(min_engine=[1,26,41]),
                       lambda s: s['files'][0].update(path='tools/rancher/harness/shear-diagnostic.js',
                                                    sha256=runner.digest(runner.PROJECT/'tools/rancher/harness/shear-diagnostic.js'))]:
            bad = copy.deepcopy(original); change(bad)
            with patch('tools.bedrock.probe.structured_payload', return_value=bad), self.assertRaises(EvidenceError):
                load_probe(runner.PROJECT, 'tools/rancher/harness/natural-egg.json')

    def test_protocol_requires_the_exact_long_case_phase_and_tick_bound(self):
        identity = {'probe_uuid': 'offline', 'stage': NATURAL_EGG_STAGE}
        version = '1.26.71.1'
        for stage, cases, phase, bound in [('feature', [NATURAL_EGG_CASE], 'initial', 12400),
                (NATURAL_EGG_STAGE, ['other'], 'initial', 12400),
                (NATURAL_EGG_STAGE, [NATURAL_EGG_CASE], 'restart', 12400),
                (NATURAL_EGG_STAGE, [NATURAL_EGG_CASE], 'initial', 6000),
                (NATURAL_EGG_STAGE, [NATURAL_EGG_CASE], 'initial', 12401)]:
            with self.assertRaises(EvidenceError): Protocol({**identity, 'stage': stage}, version, cases, phase, bound)
        p = Protocol(identity, version, [NATURAL_EGG_CASE], 'initial', NATURAL_EGG_TICKS)
        p.line('Version: '+version)
        p.line('[LV26-NET] '+json.dumps(dict(host_inode=1, net_inode=2, interfaces=['lo'], loopback_up=True)))
        for kind, tick, extra in [('READY',0,{}), ('CASE_START',0,{'case':NATURAL_EGG_CASE}),
                ('CASE_END',12400,{'case':NATURAL_EGG_CASE,'status':'observed'}), ('END',12400,{'status':'observed'})]:
            p.line('[LV26] '+json.dumps({**identity,'phase':'initial','tick':tick,'kind':kind,**extra}))
        p.complete()
        q = Protocol(identity, version, [NATURAL_EGG_CASE], 'initial', NATURAL_EGG_TICKS)
        with self.assertRaises(EvidenceError):
            q.line('[LV26] '+json.dumps({**identity,'phase':'initial','tick':12401,'kind':'READY'}))
