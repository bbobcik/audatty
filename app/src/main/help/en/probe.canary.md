# Canary Probes

Run a read-only probe on one server first, and on the others only after you have seen that result.

## When to use it

A check that behaves unexpectedly is better noticed on one server than on all of them.

Use a canary run to:

- read the same fact from a few similar servers,
- confirm that the result makes sense before you continue with the rest.

![](img/canary-flow.svg)

## Before you start

You need two to four saved profiles that already have saved host keys.

## Steps

1. Choose {menu:probes.canary}.
2. Choose the probe under **Probe**.
3. Select the profiles and select **Review selected profiles**.
4. Choose the **First profile to run**.
5. Select **Review run** and check the command and the order.
6. Select **Run canary**.
7. Read the result, then select **Run remaining profiles** if you are satisfied.

## Result

The remaining profiles run one at a time.
**Stop** ends the run.

## If it fails

- **The run stops.** A result failed or was uncertain, or a profile or host key changed.
  Later profiles are not started.
  Correct the cause and begin again.

## Related topics

- {topic:probe.connection}
- {topic:trust.host-keys}
