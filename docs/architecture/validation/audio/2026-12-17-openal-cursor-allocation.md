# OpenAL cursor allocation check, 17 December 2026

[Integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/50148047521/job/154637932040)
on `fbf65ac5dc` reported 896 bytes over 10,000 audible cursor queries.
[PR #794](https://github.com/OpenGGF/OpenGGF/actions/runs/49713190720/job/153138462988)
had reported the same value on `2202e57a9e` and passed on an unchanged retry.
The sink and its test were identical between `fbf65ac5dc` and the local
comparison at `5556bba3c8`.

## Counter control

Run from the checkout root with JDK 25. The probe stores the readings in a
preallocated array and prints only after the loop. It loads no engine code.

```sh
mkdir -p target/counter-probe
javac -d target/counter-probe tools/testing/ThreadAllocationCounterProbe.java
java -Xshare:off -Xbatch -cp target/counter-probe ThreadAllocationCounterProbe id
java -Xshare:off -Xint -cp target/counter-probe ThreadAllocationCounterProbe id
```

On Linux x64 with Temurin 25.0.5.1+2, synchronous compilation charged 896
bytes at read 5,375. Halving or doubling `-XX:CompileThresholdScaling` moved
that change to read 2,687 or 10,751. Interpreted execution showed no change
in 100,000 reads. These counts are observations, not portable thresholds.
Using `current` instead of `id` still produced a 712-byte change in one of
three runs with background compilation.

## Cursor control

The original test made 43 counter reads per invocation. With `-Xbatch`, the
125th invocation failed at 896 bytes. Making 5,332 reads before one invocation
reproduced the failure immediately. Either neighbouring count passed. More
warm-up can move this failure to another test order.

Only the allocation check now runs in an interpreted JVM. It passed all three
starting counts. A temporary sink that stored a new object in a volatile field
every 10,000th query failed at 16 bytes. The test still requires the checksum
and zero allocated bytes in one measured window. It makes no timing claim.
