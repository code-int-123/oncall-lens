# Service dependency topology

oncall-lens builds a directed graph of service dependencies from traces (Tempo or Jaeger parent and child spans), Kubernetes Services, Deployments, labels, and Ingress backends, and ServiceNow CMDB relationships. Manual YAML overrides can add edges.

## Tools

- `get_service_topology` returns the graph, optionally focused on one service and optionally at a past timestamp.
- `get_blast_radius` returns the failed service and the services that depend on it.
- `get_service_dependencies` walks upstream callers or downstream dependencies.

Edges are stored with the time they were observed, so a query at a past timestamp does not pick up later edges.

## Conflict resolution

When sources disagree, YAML wins, then traces, then Kubernetes, then CMDB. `conflicts` on the topology service records the kept source and the rejected source.

A later Kubernetes observation for the same caller replaces an earlier label mapping, so label drift does not keep both backends in the current graph.

Cycles are walked once. A missing trace simply omits that edge.

## Correlation

Root-cause ranking prefers a downstream dependency whose name appears in the incident signals. Correlation keeps alerts on services inside the blast radius.

## Access control

`topology.serviceTeams` hides services the caller cannot see. Hidden services are omitted from the node list and from edges, so an edge cannot leak a hidden neighbour.
