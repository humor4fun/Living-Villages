import test from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
// Explicit reviewed identities: runtime discovery cannot silently redefine this contract.
const expectedCases=[
  "test_clearing_entity_dispatch.EntityDispatchTests.test_default_and_clearing_worker_overloads_keep_distinct_explicit_policies",
  "test_clearing_entity_dispatch.EntityDispatchTests.test_every_native_entity_dispatch_supplies_its_declared_proof_policy",
  "test_clearing_entity_dispatch.EntityDispatchTests.test_force_read_cannot_disappear_or_escape_its_parameter_scope",
  "test_clearing_entity_dispatch.EntityDispatchTests.test_moat_namespace_and_clearing_reservation_survive_shared_helper_extraction",
  "test_clearing_entity_dispatch.EntityDispatchTests.test_pantry_and_rancher_keep_generic_entity_dispatch_and_whole_image_removal",
  "test_clearing_fixture_jobs.FixtureJobsTests.test_all_owned_synthetic_live_job_publishers_are_accounted_and_admitted",
  "test_clearing_fixture_jobs.FixtureJobsTests.test_authored_extents_cover_cells_without_changing_world_harvest_positions",
  "test_clearing_fixture_jobs.FixtureJobsTests.test_owned_failure_cleanup_and_required_settlement_defaults_cannot_clear_foreign_towns",
  "test_clearing_fixture_jobs.FixtureJobsTests.test_schema_drift_or_new_unchecked_publisher_cannot_hide_in_the_audit",
  "test_clearing_restart.RestartPlanTests.test_commands_use_same_world_directory_offline_and_never_select_backups",
  "test_clearing_restart.RestartPlanTests.test_complete_matrix_covers_each_native_participant_and_both_real_hook_edges",
  "test_clearing_restart.RestartPlanTests.test_execution_launcher_can_be_bound_without_implicit_wrapper_bootstrap",
  "test_clearing_restart.RestartPlanTests.test_initial_admission_defaults_to_six_independent_seed_resume_worlds",
  "test_clearing_restart.RestartPlanTests.test_plain_gradle_failure_cannot_be_reported_as_a_native_halt",
  "test_clearing_restart.RestartPlanTests.test_real_halt_requires_exact_hook_edge_token_and_source",
  "test_clearing_restart.RestartPlanTests.test_resume_requires_distinct_jvm_success_and_actual_native_proof_file",
  "test_clearing_restart.RestartPlanTests.test_snapshot_hashes_separate_actual_native_participants_without_copying",
  "test_clearing_restart.RestartPlanTests.test_timeout_or_infrastructure_exit_is_not_a_native_seed_pass",
  "test_clearing_return_access.ReturnAccessTests.test_disconnected_mining_range_island_is_not_a_walking_return",
  "test_clearing_return_access.ReturnAccessTests.test_native_fixture_has_valid_protection_dimensions_and_owned_failure_cleanup",
  "test_clearing_return_access.ReturnAccessTests.test_production_binds_before_dispatch_and_checks_exact_retained_stance",
  "test_clearing_return_access.ReturnAccessTests.test_retained_anchor_allows_complete_corridor_in_a_safe_order",
  "test_clearing_support_layout.SupportLayoutTests.test_actual_fixture_edits_and_protected_design_fit_its_declared_structure",
  "test_clearing_support_layout.SupportLayoutTests.test_old_observed_thirteen_block_spacing_overlaps_but_declared_regions_do_not",
  "test_clearing_support_reports.SupportReportContractTests.test_partial_four_case_contract_cannot_satisfy_the_full_native_gate",
  "test_clearing_support_reports.SupportReportContractTests.test_subset_rejects_missing_duplicate_extra_and_unrecognized_scope"
];
test('Clearing native restart and partial-report guards reject unqualified evidence without starting Java',()=>{
 const result=spawnSync('python3',['-B','-m','unittest','discover','-s','tools/java/tests','-p','test_clearing_*.py','-v'],{encoding:'utf8',timeout:15000});
 assert.equal(result.status,0,result.stdout+result.stderr);
 const actual=[...result.stderr.matchAll(/^test_\w+ \(([^\n]+)\) \.\.\. ok$/gm)].map(m=>m[1]).sort();
 assert.deepEqual(actual,expectedCases,'Missing, extra or unsuccessful protected clearing source regression');
 assert.match(result.stderr,new RegExp('Ran '+expectedCases.length+' tests'));
 assert.match(result.stderr,/\nOK\s*$/);
});
