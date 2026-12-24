# CircleUp security findings for developer review

Please assign owners today and link remediation PRs and test results here. These findings come from the [security run on commit 35be492](https://github.com/SNirmal5498/CircleUp/actions/runs/51521892781) for [PR #23](https://github.com/SNirmal5498/CircleUp/pull/23).

## Immediate triage

- [ ] DevOps and service owners should privately verify the three Gitleaks matches in Git history. The run reports 66 commits scanned and gives no finding paths. Reproduce with redaction on a trusted full clone. Revoke or rotate any real credentials immediately and keep values out of GitHub comments and PRs.
- [ ] Backend owners should prioritize eight critical and 24 high Trivy occurrences across six Maven projects. Check resolved dependencies and compatible fixes, run service tests, and document an owner and mitigation for advisories without a compatible fix.

| Maven service | High | Critical |
| --- | ---: | ---: |
| Auth | 3 | 1 |
| Call | 3 | 1 |
| Expense | 3 | 1 |
| Group | 3 | 1 |
| Media | 10 | 3 |
| User | 2 | 1 |

All six report Tomcat embed core, Guava and grpc-netty-shaded. Auth, call, expense, group and media also report jjwt-impl. Media has additional MinIO, Bouncy Castle and snappy-java findings. Use the Trivy job report to verify exact versions and advisories. Both frontend npm audits reported zero vulnerabilities.

## Configuration review

- [ ] Gateway owners should review the eight Host forwarding directives in `gateway/nginx/conf.d/default.conf.template` and verify that ingress rejects untrusted host values while preserving expected routing.
- [ ] Auth, call, expense and media owners should verify whether each service needs the Actuator `info` endpoint and test access through both ingress and permitted direct paths. The current gateway blocks `/actuator`.
- [ ] Verify three Semgrep documentation matches against live configuration. They occur in `docs/adr/0001-tech-stack-and-conventions.md`, `docs/expense-service-integration-audit.md` and `services/user-service/IMPLEMENTATION_GUIDE.md`.
- [ ] DevOps should rerun Semgrep after applying the workflow pins for 23 action references in the original run. The updated branch also pins two references added later for report-service.

Include report-service in the next scan and review its `info` and `metrics` exposure. It arrived on develop after the original scan. Link the fresh run and account for all remaining matches before closing this review.
