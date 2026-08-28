#!/usr/bin/env bash
#
# Two-phase test runner.
#
#   Phase 1  the green suite                  -- must pass
#   Phase 2  KnownFailureTest (deliverable #5) -- must FAIL
#
# Exit 0 only if both hold. A phase-2 pass is treated as a build failure: it
# would mean the documented design limitation had been changed without the
# documentation catching up.
#
# Usage:  ./run-tests.sh            both phases
#         ./run-tests.sh 1          green suite only
#         ./run-tests.sh 2          known failure only
set -uo pipefail

MVN="${MVN:-./mvnw}"
if [ ! -x "$MVN" ] && ! command -v "$MVN" >/dev/null 2>&1; then
  MVN="mvn"
fi

PHASE="${1:-all}"
RULE="================================================================================"

green_suite() {
  echo "$RULE"
  echo "PHASE 1 -- the suite that must pass"
  echo "$RULE"
  "$MVN" -q test
  return $?
}

known_failure() {
  echo
  echo "$RULE"
  echo "PHASE 2 -- the test that must FAIL (deliverable #5)"
  echo "  KnownFailureTest asserts that no overdraft fee survives on a day which,"
  echo "  in the settled ledger, does not close negative. Three do. The reasoning"
  echo "  is annotated inline in the test and in REJECTED.md."
  echo "$RULE"
  "$MVN" -q test -Dtest=KnownFailureTest -Dsurefire.failIfNoSpecifiedTests=false
  local status=$?
  echo
  if [ $status -eq 0 ]; then
    echo "UNEXPECTED: KnownFailureTest PASSED."
    echo "  The documented limitation appears to have been fixed. That is good news,"
    echo "  but REJECTED.md and the test's own annotation now describe behaviour the"
    echo "  code no longer has. Update them, then remove this phase."
    return 1
  fi
  echo "As designed: KnownFailureTest FAILED. See its inline annotation."
  return 0
}

rc=0
case "$PHASE" in
  1) green_suite || rc=1 ;;
  2) known_failure || rc=1 ;;
  *)
    if green_suite; then
      known_failure || rc=1
    else
      echo
      echo "PHASE 1 FAILED -- stopping. Phase 2 not run."
      rc=1
    fi
    ;;
esac

echo
echo "$RULE"
if [ $rc -eq 0 ]; then
  echo "RESULT: OK -- green suite passed, known failure still fails as documented."
else
  echo "RESULT: FAILED"
fi
echo "$RULE"
exit $rc
