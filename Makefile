.PHONY: api test package e2e e2e-stdio e2e-http e2e-k8s e2e-compose e2e-report

api:
	mvn -B -f connector-api/pom.xml install -DskipTests

test: api
	mvn -B test

package: api
	mvn -B -DskipTests package

e2e:
	./scripts/e2e.sh all

e2e-stdio:
	./scripts/e2e.sh stdio

e2e-http:
	./scripts/e2e.sh http

e2e-k8s:
	./scripts/e2e.sh k8s

e2e-compose:
	./scripts/e2e.sh compose

e2e-report:
	python3 scripts/e2e-report.py
