# CircleUp security findings for developer review

Please assign owners today and link remediation PRs and test results here. These findings come from the [security run on commit b9719be](https://github.com/SNirmal5498/CircleUp/actions/runs/51526459261) for [PR #23](https://github.com/SNirmal5498/CircleUp/pull/23).

## Immediate triage

- [ ] DevOps and service owners should privately verify the three Gitleaks matches in Git history. The CI log reports the match count without finding paths. Reproduce with redaction on a trusted full clone. Revoke or rotate any real credentials immediately and keep values out of GitHub comments and PRs.
- [ ] Backend owners should prioritize nine critical and 25 high Trivy occurrences across seven Maven projects. Check resolved dependencies and compatible fixes, run service tests, and document an owner and mitigation for advisories without a compatible fix.

| Maven service | High | Critical |
| --- | ---: | ---: |
| Auth | 3 | 1 |
| Call | 3 | 1 |
| Expense | 3 | 1 |
| Group | 3 | 1 |
| Media | 10 | 3 |
| Report | 1 | 1 |
| User | 2 | 1 |

Auth, call, expense, group, media, and user report Tomcat embed core, Guava and grpc-netty-shaded. Auth, call, expense, group and media also report jjwt-impl. Media has additional MinIO, Bouncy Castle and snappy-java findings. Use the Trivy job report to verify exact versions and advisories. Both frontend npm audits reported zero vulnerabilities.

## Configuration review

- [ ] Gateway owners should review the nine Host forwarding directives in `gateway/nginx/conf.d/default.conf.template` and verify that ingress rejects untrusted host values while preserving expected routing.
- [ ] Auth, call, expense, media, and report owners should verify whether each service needs the Actuator `info` endpoint. Review `metrics` on report-service as well. Test access through ingress and permitted direct paths. The current gateway blocks `/actuator`.
- [ ] Verify three Semgrep documentation matches against live configuration. They occur in `docs/adr/0001-tech-stack-and-conventions.md`, `docs/expense-service-integration-audit.md` and `services/user-service/IMPLEMENTATION_GUIDE.md`.
- [x] DevOps pinned the workflow actions. The latest Semgrep run reported zero findings for mutable action tags.

Open remediation PRs for the items confirmed by each owner. Link the code changes, relevant tests, and a fresh security run here before closing the review.
