"""Release packaging must reject stale or incomplete native isolation evidence.

Run with unittest discovery here. Inputs are synthetic reports and a disposable
launcher fixture. Origin: the Windows and macOS worker qualification gates.
"""
import tempfile
import unittest
from pathlib import Path

import qualify


class ReleaseQualificationTest(unittest.TestCase):
    def test_changed_launcher_or_qualification_invalidates_evidence(self):
        with tempfile.TemporaryDirectory() as folder:
            launcher = Path(folder) / "openggf-isolate.exe"
            launcher.write_bytes(b"first launcher")
            first = qualify.release_identity("windows", launcher)
            report = self.passing("windows", first)
            qualify.verify_report(report, "windows", first)
            launcher.write_bytes(b"other launcher")
            for replacement in (qualify.release_identity("windows", launcher),
                                dict(first, source="older"), dict(first, machine="other")):
                with self.assertRaises(ValueError):
                    qualify.verify_report(report, "windows", replacement)

    def test_missing_ambiguous_and_inconclusive_results_block_release(self):
        signature = dict(source=qualify.source_digest("macos"), machine="arm64", developerTeam="ABCDEFG123")
        good = self.passing("macos", signature)
        qualify.verify_report(good, "macos", signature)
        records = good["results"]
        extra = dict(check="new_required_probe", required=True, verdict="fail")
        for invalid in (records[1:], records + records[:1], records + [extra],
                        [dict(records[0], verdict="inconclusive")] + records[1:]):
            with self.assertRaises(ValueError):
                qualify.verify_report(dict(good, results=invalid), "macos", signature)
        with self.assertRaises(ValueError):
            qualify.verify_report(good, "macos", dict(signature, developerTeam="DIFFERENT1"))
        adhoc = dict(source=signature["source"], machine="arm64")
        with self.assertRaises(ValueError):
            qualify.verify_report(dict(good, identity=adhoc), "macos", adhoc)

    def test_omitting_worker_boundary_checks_cannot_approve_either_platform(self):
        for mode in ("windows", "macos"):
            identity = dict(machine="test", source=qualify.source_digest(mode), developerTeam="EXAMPLE")
            report = self.passing(mode, identity)
            for name in ("environment_not_inherited", "contract_stdin_not_pipe", "cross_session_scratch_denied"):
                with self.subTest(mode=mode, check=name), self.assertRaisesRegex(ValueError, name):
                    trimmed = [r for r in report["results"] if r["check"] != name]
                    qualify.verify_report(dict(report, results=trimmed), mode, identity)

    @staticmethod
    def passing(mode, identity):
        checks = """contract_no_argument contract_two_arguments contract_relative_path
            contract_wrong_runtime_layout contract_stdin_not_pipe
            worker_starts user_file_read_denied user_dir_list_denied user_dir_write_denied
            runtime_write_denied loopback_tcp_denied loopback_udp_denied external_tcp_denied
            dns_resolution_denied process_creation_denied native_code_from_scratch_denied
            worker_killed_when_launcher_killed worker_killed_when_host_dies native_memory_limited
            environment_not_inherited protocol_binary_echo launch_main_class_and_jar heap_capped_512m
            scratch_read_write stdout_protocol_only exit_code_zero inbound_listen_unreachable
            worker_exit_status_passed_through worker_killed_when_launcher_terminated
            pasteboard_unreachable windowserver_unreachable mach_lookup_denied supervisor_signal_denied
            scratch_parent_write_denied cross_session_scratch_denied scratch_removed_after_exit
            scratch_removed_after_launcher_killed worker_killed_when_reaper_killed"""
        return dict(mode=mode, identity=identity, results=[
            dict(check=name, required=True, verdict="pass") for name in checks.split()
        ])
