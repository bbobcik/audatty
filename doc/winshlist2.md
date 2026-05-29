# SSH Client Advanced Operations Wishlist

## 1. Purpose

This document captures selected advanced feature ideas for a modern SSH client aimed at experienced DevOps engineers, SREs, platform engineers, and developers working with large Linux server estates.

The goal is not merely to reproduce existing terminal functionality, but to turn SSH sessions into safer, more contextual, more observable operational workspaces.

Each wishlist item is structured so it can later be expanded into:

* Architecture Decision Records
* functional specifications
* implementation epics
* UI/UX designs
* integration contracts
* test scenarios

## 2. Target Audience

Primary users:

* senior/veteran DevOps engineers
* SREs
* platform engineers
* backend developers working with remote Linux systems
* incident responders
* infrastructure maintainers

Assumed user characteristics:

* comfortable with Linux, SSH, tmux, systemd, containers, Kubernetes, logs, tunnels, and shell workflows
* frequently works across production/staging/development environments
* may manage many hosts and services
* needs speed, but also strong guardrails against operational mistakes
* values transparency and control over “magic”

## 3. Design Principles

### 3.1 Do Not Treat SSH as Only a Terminal

The client should model SSH as a multiplexed connection substrate supporting:

* interactive shell channels
* no-PTY exec channels
* SFTP channels
* tunnel channels
* tmux control-mode channels
* helper/subsystem channels

The terminal is only one consumer of the SSH connection.

### 3.2 Preserve Operator Control

The client may suggest, warn, analyze, or visualize, but should not silently perform dangerous actions.

For high-risk actions, prefer:

* preview
* confirmation
* dry-run
* explicit operator intent
* visible command disclosure

### 3.3 Prefer Structured Channels Over Shell Injection

When possible:

* use SFTP for file reads
* use no-PTY exec for bounded probes
* use tmux control mode for tmux integration
* use a remote helper protocol for complex structured introspection

Avoid injecting diagnostic commands into the user’s interactive shell unless explicitly requested.

### 3.4 Make Risk Visible

Production context, privilege level, host role, tunnel exposure, expiring credentials, and connection path should be visible in the UI.

The client should help prevent:

* “wrong terminal” mistakes
* pasting dangerous commands into production
* accidentally operating on a primary database
* leaving root shells idle
* forgetting active tunnels
* working with stale mental models of a host

## 4. Capability Index

| ID         | Capability                                           |    Priority | Complexity |
| ---------- | ---------------------------------------------------- | ----------: | ---------: |
| SSH-WL-003 | Per-session blast radius display                     |        High |     Medium |
| SSH-WL-004 | Native tunnel manager                                |        High |     Medium |
| SSH-WL-005 | Connection path visualization                        | Medium-High |     Medium |
| SSH-WL-007 | Privilege escalation awareness                       |        High |     Medium |
| SSH-WL-009 | Structured remote probes                             |        High |     Medium |
| SSH-WL-014 | Canary-then-batch workflow                           | Medium-High |       High |
| SSH-WL-016 | “What changed since last time?”                      |        High |     Medium |
| SSH-WL-018 | First-class containers and Kubernetes hops           | Medium-High |       High |
| SSH-WL-020 | Integrated latency, packet loss, and terminal health |      Medium |     Medium |

---

# SSH-WL-003: Per-Session Blast Radius Display

## Intent

Before and during an SSH session, show the operator what is at stake.

The client should make it immediately clear whether the current target is:

* production or non-production
* customer-impacting
* a primary database
* a load-balanced application node
* a bastion
* a Kubernetes node
* a legacy unmanaged system
* subject to active incident/change-freeze status

## Problem Statement

Veteran operators often connect to many visually similar terminals. The most dangerous failures are not caused by ignorance of commands, but by context confusion:

* “I thought this was staging.”
* “I did not realize this was the primary.”
* “I forgot this host was receiving live traffic.”
* “I restarted the only healthy node.”

Existing SSH clients usually expose hostnames, labels, and colors, but they rarely show an operational risk summary.

## Functional Requirements

The client should display a per-session context panel containing, where available:

* hostname
* environment
* service/application
* host role
* owner/team
* production/staging/development classification
* customer-impact rating
* active incidents
* change-freeze status
* maintenance-window status
* traffic/load-balancer role
* primary/replica role for databases
* cluster membership
* last deployment time
* backup status, if applicable
* known warnings

## Example UI Summary

```text
Host: pg-prod-eu-primary
Environment: production
Service: billing
Role: PostgreSQL primary
Customer impact: high
Replicas: 2 healthy, 1 lagging
Backups: last successful 01:00
Active incident: INC-48291
Change freeze: active

Risk: HIGH
```

## Suggested Data Sources

Possible integrations:

* static connection profile metadata
* YAML/JSON local inventory
* CMDB
* service catalog
* Prometheus
* Consul
* Kubernetes API
* cloud provider APIs
* load balancer APIs
* deployment system
* incident management system
* custom remote helper

## Minimal Data Model

```yaml
host:
  id: pg-prod-eu-primary
  hostname: pg-prod-eu-primary.internal
  environment: production
  service: billing
  role: postgres-primary
  owner: payments-platform
  customerImpact: high
  riskLevel: high
  metadata:
    region: eu
    datacenter: dc1
    cluster: billing-db-prod
```

## User Stories

### Story 1: Show production risk before connect

As an operator, I want to see that a host is production before I connect, so that I mentally switch into the right mode.

### Story 2: Show database primary status

As an operator, I want the client to warn me when I am connected to a writable primary database host, so that I avoid treating it like a replica.

### Story 3: Show incident association

As an incident responder, I want sessions related to an active incident to show the incident ID, so that transcripts and actions can later be correlated.

## ADR Topics

* Should blast-radius metadata be stored locally, fetched dynamically, or both?
* What is the trust model for remote self-reported host metadata?
* Should the client block high-risk connections without a reason/ticket?
* How should missing metadata be represented?
* Should risk rules be configurable per organization?

## Acceptance Criteria

* The session UI displays environment, service, role, and risk classification when metadata exists.
* Production sessions are visually distinguishable.
* The client can operate with partial metadata.
* Missing metadata does not prevent connection unless policy explicitly requires it.
* Risk metadata is available to other features, such as paste warnings and privilege escalation warnings.

---

# SSH-WL-004: Native Tunnel Manager

## Intent

Provide first-class lifecycle management for SSH local, remote, dynamic, and possibly Unix-domain socket forwards.

The user should not have to remember which tunnels are active, which local ports were chosen, or which production systems are exposed through them.

## Problem Statement

SSH tunneling is powerful but operationally opaque.

Common problems:

* forgotten active tunnels
* port conflicts
* unclear tunnel ownership
* production DB accidentally exposed on localhost
* duplicate tunnels to same target
* dynamically allocated remote ports not surfaced clearly
* no easy mapping from tunnel to application purpose
* tunnel failure hidden in terminal noise

## Functional Requirements

The client should support:

* local TCP forwarding
* remote TCP forwarding
* dynamic SOCKS forwarding
* optional Unix-domain socket forwarding
* tunnel recipes
* tunnel status dashboard
* bytes transferred
* active client connection count, where available
* tunnel restart
* tunnel pause/stop
* tunnel auto-close when workspace ends
* generated connection strings
* risk classification for tunnel targets

## Example Tunnel Dashboard

```text
Workspace: Billing Incident INC-48291

LOCAL FORWARDS
  postgres   127.0.0.1:15432 -> pg-prod-eu-primary:5432     active, 2 clients
  app-http   127.0.0.1:18080 -> app-prod-eu-17:8080         active, 1 client

REMOTE FORWARDS
  callback   bastion-eu:42837 -> localhost:3000             active

SOCKS
  prod-socks 127.0.0.1:1080 via bastion-eu                  active
```

## Tunnel Recipe Example

```yaml
name: prod-postgres-readonly
description: Local tunnel to production PostgreSQL primary
risk: high
requires:
  ticket: true
  reason: true
forwards:
  - name: postgres
    type: local
    bindHost: 127.0.0.1
    bindPort: 15432
    targetHost: pg-prod-eu-primary.internal
    targetPort: 5432
postStart:
  show:
    - jdbcUrl
    - psqlCommand
```

## Generated Helper Output

```text
JDBC:
jdbc:postgresql://localhost:15432/billing

psql:
psql -h localhost -p 15432 -U readonly billing
```

## User Stories

### Story 1: Start a named tunnel recipe

As a developer, I want to start all required tunnels for a remote project with one action.

### Story 2: See active production tunnels

As a DevOps engineer, I want to see which active tunnels point to production systems, so that I do not leave sensitive access open accidentally.

### Story 3: Auto-close workspace tunnels

As an operator, I want tunnels opened for an incident workspace to close automatically when the workspace ends.

## ADR Topics

* Should tunnels belong to connection profiles, workspaces, or standalone tunnel profiles?
* How should tunnel state be persisted?
* How should dynamically allocated remote ports be reported and remembered?
* Should the client support tunnel health checks?
* Should tunnel creation be policy-controlled?

## Acceptance Criteria

* User can create local, remote, and dynamic forwards from the UI.
* User can define reusable tunnel recipes.
* Active tunnels are visible in a dashboard.
* Tunnel errors are surfaced clearly.
* Production or high-risk tunnels are visually marked.
* Tunnels can be stopped independently from the shell session.

---

# SSH-WL-005: Connection Path Visualization

## Intent

Show the full logical path between the local workstation and the target resource.

This is especially useful when connections involve bastions, jump hosts, VPNs, proxy commands, Kubernetes nodes, containers, or nested SSH.

## Problem Statement

In complex environments, the operator may not know or remember the actual connection path.

Examples:

```text
laptop -> corporate VPN -> bastion -> private host
laptop -> public bastion -> Kubernetes node -> pod shell
laptop -> SSH jump host -> customer environment -> legacy server
```

When something fails, the user needs to know where:

* DNS failed
* host key verification occurred
* authentication failed
* tunnel failed
* latency was introduced
* agent forwarding became active
* port forwarding exists

## Functional Requirements

The client should visualize:

* local endpoint
* SSH target
* intermediate bastions/jump hosts
* proxy commands
* tunnel hops
* final host
* nested execution contexts, where detectable
* authentication method per hop
* host-key/certificate status per hop
* latency per hop, where measurable
* active forwards associated with path

## Example Visualization

```text
Local workstation
  └── VPN: corp-vpn
      └── SSH: bastion-eu-01
          └── SSH: app-prod-eu-17
              └── container: billing-api
```

With annotations:

```text
bastion-eu-01
  host key: verified by Company Host CA
  auth: user certificate, expires in 37m
  agent forwarding: disabled
  latency: 34 ms

app-prod-eu-17
  host key: verified
  auth: public key
  environment: production
  latency from bastion: 4 ms
```

## User Stories

### Story 1: Understand where I am

As an operator, I want to see the full connection chain, so that I know whether I am on a bastion, target host, container, or Kubernetes pod.

### Story 2: Diagnose connection failures

As a developer, I want failed connection attempts to identify which hop failed.

### Story 3: Audit risky forwarding

As a security-conscious user, I want to see where agent forwarding or tunnels are active in the path.

## ADR Topics

* What is the internal model of a connection path?
* How should ProxyJump, ProxyCommand, and nested client-managed SSH sessions be represented?
* Can nested contexts be detected from shell integration?
* Should the path visualizer include Kubernetes/container contexts?
* How should the client handle user-created nested SSH commands inside a shell?

## Acceptance Criteria

* Direct connections show a one-hop path.
* Jump-host connections show each hop.
* Failed connection attempts identify the failing hop where possible.
* Host-key/auth status can be displayed per managed SSH hop.
* Connection path information is available to session UI and logs.

---

# SSH-WL-007: Privilege Escalation Awareness

## Intent

Detect and visualize when the user moves from a normal account into a privileged context, especially root.

The client should help prevent idle or accidental privileged sessions.

## Problem Statement

A root shell on a production server is high-risk. Operators may leave such shells open after troubleshooting, forget which pane is privileged, or paste dangerous commands into them.

Existing terminals cannot reliably know privilege state unless shell integration or heuristics are used. Even imperfect detection is useful if represented as advisory rather than authoritative.

## Functional Requirements

The client should detect or infer:

* normal user shell
* root shell
* sudo session
* `sudo -i`
* `sudo su -`
* `su -`
* `doas`
* container root shell
* Kubernetes exec shell
* namespace-entered shell
* SSH nested as different user

The UI should show:

* current apparent user
* privilege state
* escalation timestamp
* idle time since last command
* idle time since last input
* risk badge

## Example UI Badge

```text
prod / app-prod-eu-17 / ROOT SHELL / idle 7m
```

## Detection Methods

Possible signals:

* shell integration marker containing username, UID, effective UID
* prompt metadata
* OSC title/current-directory metadata
* periodic no-PTY probe, if safe and explicit
* parsing prompt heuristics
* detecting known commands typed by user
* remote helper
* tmux pane metadata, where available

## Warning Example

```text
You have had a root shell open on:

    pg-prod-eu-primary

for 12 minutes.
No command has been executed for 7 minutes.

Options:
    [Keep open]
    [Send "exit"]
    [Remind later]
```

## User Stories

### Story 1: Highlight root shells

As an operator, I want root shells to be visually obvious, so that I avoid confusing them with normal user shells.

### Story 2: Warn on idle privileged shell

As a security-conscious user, I want to be warned when a root shell has been idle for too long.

### Story 3: Strengthen paste policy in privileged shell

As an operator, I want dangerous paste warnings to be stricter when the shell is privileged.

## ADR Topics

* Should privilege detection be advisory or enforced?
* Which detection mechanisms are acceptable without remote helper installation?
* Should the client ever automatically send `exit`?
* How should nested privilege contexts be represented?
* How should false positives and false negatives be handled?

## Acceptance Criteria

* UI can represent normal, suspected privileged, and confirmed privileged states.
* Root/privileged state can influence paste-warning policy.
* Idle warnings can be configured.
* Detection can be disabled per connection profile.
* The client never silently executes privilege-related commands.

---

# SSH-WL-009: Structured Remote Probes

## Intent

Provide reusable, transparent, structured remote diagnostics without requiring the user to repeatedly type common commands.

The probes should answer common operational questions while remaining auditable and understandable.

## Problem Statement

DevOps engineers frequently run the same diagnostic commands:

* OS version
* uptime
* load average
* disk usage
* failed systemd units
* listening ports
* recent logs
* certificate expiry
* time synchronization
* package versions
* process status
* container status

Doing this manually is repetitive, error-prone, and inconsistent.

## Functional Requirements

The client should provide a probe panel with named probes.

Each probe should define:

* name
* description
* command or implementation
* required capabilities
* risk level
* timeout
* parser
* output schema
* display renderer

## Probe Definition Example

```yaml
id: systemd.failed-units
name: Failed systemd units
risk: read-only
requires:
  commands:
    - systemctl
implementation:
  type: exec
  pty: false
  command: systemctl --failed --no-pager --plain
timeout: 5s
parser:
  type: text-table
```

## Probe Result Example

```yaml
probe: systemd.failed-units
host: app-prod-eu-17
status: warning
items:
  - unit: billing-worker.service
    state: failed
    description: Billing Worker
```

## Minimal Probe Categories

Initial probe set:

* OS identity
* kernel version
* uptime/load
* disk usage
* memory usage
* failed systemd units
* listening sockets
* time sync
* DNS resolution test
* certificate expiry for selected paths
* package version
* process search
* log tail
* tmux availability
* container runtime availability

## User Stories

### Story 1: Run common health checks

As an operator, I want to run common health checks from a panel, so that I do not repeatedly type boilerplate commands.

### Story 2: Inspect command before execution

As a veteran user, I want to see the exact command before running a probe.

### Story 3: Use structured output

As a platform engineer, I want probe results to be structured, so that they can be compared across hosts and over time.

## ADR Topics

* Should probes be implemented as no-PTY exec, remote helper calls, or both?
* How should probe definitions be stored and versioned?
* Should users be able to define custom probes?
* How should localization/locale-dependent command output be handled?
* How should probes work on non-systemd systems?

## Acceptance Criteria

* Probe commands are visible before execution.
* Probe execution does not inject commands into the interactive shell.
* Probe results include status, raw output, parsed output, duration, and exit code.
* Probe failures are visible and non-fatal.
* Users can run probes on the current host.
* Probe definitions are extensible.

---

# SSH-WL-014: Canary-Then-Batch Workflow

## Intent

Support controlled execution of an operator-reviewed action across multiple hosts using a canary-first rollout pattern.

This feature sits between single-host interactive SSH and full automation tools such as Ansible or orchestration platforms.

## Problem Statement

Operators often need to perform actions across a group of hosts, but not blindly.

A common manual pattern:

```text
1. run on one host
2. observe result
3. run on three more
4. observe result
5. run on the rest
```

Existing SSH clients rarely model this workflow explicitly.

## Functional Requirements

The client should support:

* target host group selection
* command/action preview
* canary selection
* batch size configuration
* max concurrency
* per-host result collection
* health check after each batch
* pause/continue/abort controls
* rollback command definition
* audit log
* dry-run mode, where supported
* production guardrails

## Workflow Example

```yaml
name: Restart billing-api safely
targets:
  group: billing-api-prod
strategy:
  canary:
    count: 1
  batches:
    - count: 3
    - count: 10
    - count: remaining
  maxConcurrency: 5
action:
  command: sudo systemctl restart billing-api
healthCheck:
  command: curl -fsS http://localhost:8080/health
rollback:
  command: sudo systemctl restart billing-api-old
requires:
  ticket: true
  confirmation: true
```

## UI Flow

```text
Step 1: Select target group
Step 2: Review command/action
Step 3: Choose canary host
Step 4: Execute canary
Step 5: Show result and health check
Step 6: Continue to next batch or abort
Step 7: Export operation report
```

## User Stories

### Story 1: Run canary first

As an operator, I want to run a risky action on one host first, so that I can observe the result before affecting the fleet.

### Story 2: Pause between batches

As an incident responder, I want to manually approve each batch, so that I remain in control.

### Story 3: Collect per-host outcomes

As a platform engineer, I want a result table showing success/failure per host.

## ADR Topics

* Is this feature an SSH-client concern or an external automation concern?
* Should the client support arbitrary commands or only predefined actions?
* How should target groups be defined?
* How should credentials be reused across many hosts?
* Should mutating actions be policy-controlled?
* Should this integrate with Ansible or remain independent?

## Acceptance Criteria

* User can define a target list.
* User can run a command/action on a canary host first.
* User can approve or abort subsequent batches.
* Results are collected per host.
* Failed hosts are clearly marked.
* The client records a structured operation log.
* Production operations can require reason/ticket confirmation.

---

# SSH-WL-016: “What Changed Since Last Time?”

## Intent

On connection, show meaningful differences between the current host state and the last known snapshot captured by the client.

## Problem Statement

Operators often reconnect to a host and need to know what changed:

* reboot happened
* kernel updated
* disk filled
* failed services appeared
* package changed
* certificate is close to expiry
* config file changed
* service version changed
* system role changed

Without assistance, the operator must rediscover this manually.

## Functional Requirements

The client should support host snapshots containing selected facts.

Example snapshot items:

* OS identity
* kernel version
* boot time
* uptime
* disk usage
* failed systemd units
* selected package versions
* selected config file checksums
* certificate expiry
* listening ports
* service versions
* container image versions

The client should compare current probe results against the previous snapshot and display differences.

## Example Output

```text
Changes since your last session on 2026-05-28 22:10:

  Reboot detected:
    previous boot: 2026-05-13 04:12
    current boot:  2026-05-29 01:03

  Disk usage:
    /var: 68% -> 91%

  Failed units:
    previous: none
    current:
      billing-worker.service

  Package:
    billing-api: 2026.05.12 -> 2026.05.28

  Certificate:
    /etc/ssl/app.pem expires in 9 days
```

## Snapshot Configuration Example

```yaml
snapshot:
  enabled: true
  probes:
    - os.identity
    - kernel.version
    - boot.time
    - disk.usage
    - systemd.failed-units
    - certificate.expiry
  files:
    - path: /etc/nginx/nginx.conf
      mode: checksum
    - path: /etc/app/app.conf
      mode: checksum
```

## User Stories

### Story 1: Detect reboot

As an operator, I want to know whether the host rebooted since my last visit.

### Story 2: Detect disk growth

As a DevOps engineer, I want to see whether disk usage changed significantly.

### Story 3: Detect config drift

As a platform engineer, I want selected configuration files to show checksum changes.

## ADR Topics

* Where should snapshots be stored?
* Should snapshots be per user, per workspace, or per host?
* Which probes are safe to run automatically?
* Should snapshot capture be explicit or automatic?
* How should sensitive file checksums be handled?
* How long should historical snapshots be retained?

## Acceptance Criteria

* Client can store a previous snapshot for a host.
* Client can capture a new snapshot using configured probes.
* Client can display a diff between snapshots.
* Snapshot probing can be disabled per profile.
* Snapshot data is timestamped and associated with a host identity.
* Snapshot errors do not block SSH connection.

---

# SSH-WL-018: First-Class Containers and Kubernetes Hops

## Intent

Represent containers, Kubernetes pods, and nested execution contexts as first-class session locations rather than opaque shell commands.

## Problem Statement

Modern operational access often proceeds through layers:

```text
ssh bastion
kubectl exec -it pod -- bash
```

or:

```text
ssh host
docker exec -it container bash
```

or:

```text
ssh host
podman exec -it container bash
```

The user is no longer simply “on host X”. They may be inside:

* a container
* a Kubernetes pod
* a namespace
* a container running as root
* a production namespace
* a specific deployment version

Most SSH clients do not represent this nested location.

## Functional Requirements

The client should detect or support explicit entry into:

* Docker containers
* Podman containers
* Kubernetes pods
* Kubernetes namespaces
* Kubernetes containers within pods
* `nsenter` contexts
* possibly systemd-nspawn/machinectl contexts

The UI should show nested context:

```text
prod-eu / k8s namespace billing / pod billing-api-7d8f / container app
```

## Possible Actions

For Kubernetes contexts:

* open pod shell
* show pod logs
* show previous pod logs
* show deployment
* show replica set
* show events
* port-forward service/pod
* copy pod name
* copy namespace
* open YAML view

For container runtime contexts:

* open shell in container
* show logs
* inspect container
* show image
* show exposed ports
* show mounts
* show restart policy

## Context Model Example

```yaml
executionContext:
  type: kubernetes-container
  sshHost: bastion-eu-01
  cluster: prod-eu
  namespace: billing
  pod: billing-api-7d8f9c9d89-jx4ml
  container: app
  user: root
  riskLevel: high
```

## User Stories

### Story 1: Show current nested context

As an operator, I want the UI to show when I am inside a container or Kubernetes pod.

### Story 2: Open logs from current pod

As a Kubernetes user, I want to open logs for the current pod in a new pane.

### Story 3: Start port-forward from selected service

As a developer, I want to start a Kubernetes port-forward using a GUI action.

## ADR Topics

* Should Kubernetes integration call `kubectl` remotely, locally, or through a helper?
* How should kubeconfig contexts be discovered and trusted?
* Should container detection be heuristic or explicit?
* How should nested contexts influence risk and paste policies?
* Should the client support direct Kubernetes API integration, or only SSH-mediated access?
* How should terminal sessions entered manually via `kubectl exec` be detected?

## Acceptance Criteria

* UI can represent at least one nested execution context.
* User can explicitly open a container/pod shell through the client.
* Kubernetes namespace/pod/container information is visible.
* Context state can affect risk display.
* Feature degrades gracefully when Docker/Podman/kubectl are unavailable.

---

# SSH-WL-020: Integrated Latency, Packet Loss, and Terminal Health

## Intent

Expose connection and terminal health metrics to help diagnose poor interactive experience and distinguish network, server, SSH, and rendering problems.

## Problem Statement

Operators often experience vague symptoms:

* terminal feels laggy
* typing appears delayed
* output arrives in bursts
* session freezes after laptop sleep
* tunnel is slow
* bastion is overloaded
* terminal rendering consumes CPU
* connection silently died
* flow control is stuck

Existing clients often hide internal transport/channel/rendering state.

## Functional Requirements

The client should expose a health panel containing:

* SSH connection status
* reconnect count
* last successful read/write timestamp
* keepalive status
* measured round-trip time
* bytes sent/received
* active channel count
* per-channel throughput
* per-channel idle time
* terminal render queue size
* terminal repaint rate
* dropped/coalesced repaint events
* channel window pressure, if available
* tunnel throughput
* last rekey time
* selected cipher/KEX/MAC
* compression status

## Example Health Panel

```text
Connection Health

SSH:
  status: connected
  RTT: 42 ms
  last receive: 1.2 s ago
  last send: 0.3 s ago
  rekey: 18 min ago
  cipher: chacha20-poly1305
  compression: none

Channels:
  shell #0: active, idle 3s, rx 24 MB, tx 42 KB
  sftp  #1: idle, rx 1.1 MB, tx 14 KB
  local forward postgres: active, 2 clients, rx 80 MB, tx 11 MB

Terminal:
  render queue: normal
  repaint rate: 30 fps
  scrollback memory: 84 MB
```

## Diagnostic Use Cases

### Network issue

```text
High RTT and delayed keepalive replies indicate network/VPN/bastion path problem.
```

### Remote command flood

```text
Channel throughput is high and render queue is growing.
Terminal output, not SSH transport, is the bottleneck.
```

### Dead session

```text
No receive for N seconds, keepalive failed, reconnect suggested.
```

### Tunnel issue

```text
Forwarding channel has active client but no remote response.
```

## User Stories

### Story 1: Diagnose lag

As an operator, I want to see whether lag is caused by network RTT or local rendering backlog.

### Story 2: Monitor tunnels

As a developer, I want to see bytes and active clients for each tunnel.

### Story 3: Reconnect after failure

As a user, I want the client to detect a dead connection and offer reconnection.

## ADR Topics

* How should RTT be measured?
* Which metrics are available from the SSH library?
* Should keepalives be protocol-level, application-level, or both?
* How should metrics be sampled and retained?
* Should terminal renderer metrics be exposed only in debug mode?
* How should health information be displayed without overwhelming users?

## Acceptance Criteria

* Client displays basic connection health.
* Client records last receive/send time.
* Client exposes active channel count.
* Client can show per-tunnel activity.
* Terminal renderer exposes at least basic queue/repaint diagnostics.
* Health panel can distinguish connection-level and rendering-level symptoms.

---

# 5. Cross-Cutting Requirements

## 5.1 Policy Engine

Several features require shared policy decisions:

* production connection requires reason
* root shell idle timeout
* dangerous paste confirmation
* high-risk tunnel warning
* mutating batch operation approval
* read-only mode restrictions

A simple policy model should be introduced early.

Example:

```yaml
policy:
  production:
    requireReason: true
    multilinePaste: confirm
    rootIdleWarning: 5m
    highRiskTunnelWarning: true
  batchOperations:
    requireTicket: true
    defaultCanary: true
```

## 5.2 Workspace Model

Many features should attach to a workspace rather than an individual terminal tab.

Workspace-owned resources may include:

* SSH connections
* shell channels
* tmux sessions
* tunnels
* SFTP panels
* notes
* incident ID
* runbooks
* transcripts
* host snapshots
* health metrics

## 5.3 Structured Event Log

The client should emit internal structured events:

```yaml
event:
  type: tunnel.started
  workspace: inc-48291
  host: bastion-eu
  timestamp: 2026-05-29T02:14:08Z
  details:
    local: 127.0.0.1:15432
    remote: pg-prod-eu-primary:5432
```

Useful event types:

* connection.opened
* connection.closed
* connection.failed
* channel.opened
* tunnel.started
* tunnel.stopped
* probe.executed
* privilege.escalated
* batch.started
* batch.host.completed
* snapshot.captured
* context.changed
* health.warning

## 5.4 Extensibility

The implementation should allow adding:

* custom probes
* custom tunnel recipes
* custom risk rules
* custom host metadata providers
* custom workspace templates
* custom renderers for probe output

## 5.5 Security and Privacy

Sensitive data may appear in:

* session transcripts
* probe output
* file snapshots
* tunnel metadata
* host metadata
* command templates
* incident notes

The client should support:

* local encryption of workspace/session data
* configurable retention
* redaction rules
* opt-out per profile
* clear marking of what is logged

---

# 6. Suggested Implementation Roadmap

## Phase 1: Foundations

Implement or formalize:

* connection profile model
* workspace model
* SSH channel abstraction
* tunnel abstraction
* structured event log
* basic risk metadata
* health metrics collection

## Phase 2: High-Value Operator Features

Implement:

* SSH-WL-003: blast radius display
* SSH-WL-004: native tunnel manager
* SSH-WL-020: connection and terminal health panel
* initial policy engine

## Phase 3: Context and Diagnostics

Implement:

* SSH-WL-009: structured remote probes
* SSH-WL-016: snapshot diff / “what changed”
* SSH-WL-005: connection path visualization

## Phase 4: Safety and Privilege Awareness

Implement:

* SSH-WL-007: privilege escalation awareness
* policy-driven warnings
* root idle warnings
* paste-risk integration

## Phase 5: Advanced Operations

Implement:

* SSH-WL-014: canary-then-batch workflow
* SSH-WL-018: containers and Kubernetes context support

---

# 7. ADR Backlog

Suggested ADRs to create from this wishlist:

1. ADR: Workspace model for SSH sessions and operational context
2. ADR: Host metadata and blast-radius data model
3. ADR: SSH tunnel lifecycle architecture
4. ADR: Connection path model and visualization
5. ADR: Remote probe execution strategy
6. ADR: Snapshot storage and host-state diffing
7. ADR: Privilege escalation detection model
8. ADR: Policy engine for high-risk SSH operations
9. ADR: Batch/canary operation execution model
10. ADR: Kubernetes/container context integration strategy
11. ADR: Connection and terminal health telemetry model
12. ADR: Local audit/event log and privacy model

---

# 8. Initial Implementation Epics

## Epic A: Workspace and Metadata Core

Scope:

* workspace entity
* host metadata model
* session metadata
* structured event log
* basic UI surfaces

Depends on:

* none

Enables:

* blast radius
* tunnels
* snapshots
* health
* audit context

## Epic B: Tunnel Manager

Scope:

* local/remote/dynamic forwards
* tunnel recipes
* tunnel dashboard
* tunnel lifecycle events
* generated connection strings

Depends on:

* workspace core

## Epic C: Probe Engine

Scope:

* probe definition format
* no-PTY exec runner
* timeout handling
* result model
* parser/rendering model
* initial built-in probes

Depends on:

* SSH exec support
* workspace core

## Epic D: Snapshot Diff

Scope:

* snapshot capture
* snapshot persistence
* snapshot comparison
* “what changed” panel

Depends on:

* probe engine

## Epic E: Health Telemetry

Scope:

* connection metrics
* channel metrics
* tunnel metrics
* terminal render metrics
* health panel

Depends on:

* SSH channel abstraction
* terminal renderer instrumentation

## Epic F: Privilege Awareness

Scope:

* privilege state model
* root/sudo detection
* idle privileged shell warning
* policy hooks

Depends on:

* terminal/session state tracking
* policy engine

## Epic G: Advanced Operations

Scope:

* canary-then-batch workflow
* target group model
* per-host result collection
* rollback command metadata
* operation report

Depends on:

* probe engine
* policy engine
* workspace model

## Epic H: Containers and Kubernetes

Scope:

* container runtime detection
* Kubernetes context model
* pod/container shell actions
* log actions
* port-forward actions
* nested context display

Depends on:

* probe engine
* connection path model
* policy engine

---

# 9. Non-Goals for Initial Implementation

The first implementation should not attempt to provide:

* full configuration-management replacement
* full Ansible/Salt replacement
* full Kubernetes IDE
* autonomous production remediation
* server-side enforcement of all policies
* enterprise-grade audit replacement
* perfect privilege detection without remote cooperation
* perfect nested shell/context detection
* SIEM integration
* multi-user collaborative session sharing

These may be future directions, but the initial product should focus on high-value local-client ergonomics and safety.

---

# 10. Summary

The selected wishlist items point toward an SSH client that behaves as an operational workbench rather than a simple terminal launcher.

The central concepts are:

* workspace
* host context
* risk visibility
* structured probes
* tunnel lifecycle
* privilege awareness
* state snapshots
* connection path
* health telemetry
* controlled multi-host operations
* container/Kubernetes context

The implementation should remain transparent and operator-controlled. The client may assist, warn, visualize, and orchestrate, but dangerous remote actions should remain explicit and reviewable.
