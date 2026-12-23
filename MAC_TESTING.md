# Left to test on a Mac

The demo was built and tested on Linux with CUDA. The Metal driver (`tornado-drivers-metal`) is on the class path, but **none of this has run
on a Mac**. There is no cuFFT there, so the page should say "no glare".

You need Apple silicon, JDK 25 (arm64), and 2 GB of free memory.

```bash
git clone https://github.com/mikepapadim/inferno4j && cd inferno4j
uname -m                                   # arm64
java -XshowSettings:properties -version 2>&1 | grep -E 'os.arch|java.specification.version'   # aarch64 and 25
unset TORNADOVM_HOME
```

## Checklist

- [ ] **1. Metal is picked.** `./run.sh --plain` ends with `the GPU answers after ... ms` and names the Apple GPU. If it reports an error, stop
      here and report it. Ctrl+C stops the server.
- [ ] **2. It works.** Open http://localhost:8095 and play the first level. Lamps throw shadows, doors open, monsters shoot back. Try each
      choice under "Light"; if "Cleaned by a network" is missing, the log says why. Black squares, or a picture that stays grainy with one of the first two, are a failure.
- [ ] **3. The tests pass.** `./mvnw package`. The one for cuFFTDx is skipped; those that use cuFFT will fail and need another way there.
- [ ] **4. JBang works.** `jbang inferno`, then step 2 again.
- [ ] **5. Leyden works.** `./run.sh --rebuild` prints `Recording the AOT cache, once`, then starts. Stop it and run `./run.sh`: it starts without
      recording. There must be no `[error][aot]` line.
- [ ] **6. Times.** Fill in the table from the log and from the line below the picture on the page.

| | `./run.sh --plain` | `./run.sh` |
|---|---|---|
| Quarkus started in | | |
| Ready on the GPU after | | |
| Time on the page (ms) | | |

## If something fails

Open an issue with:

- the Mac's chip and macOS version (`sysctl -n machdep.cpu.brand_string; sw_vers`), and `java -version`
- the whole output of the command, and `target/quarkus-app/recording.log` for step 5
- a screenshot for step 2

When all of it passes, change the Mac note in the README and delete this file.
