# Performance

Measured with 100 bots walking in circles on Paper 26.2, view distance 10, no real checks. The server and the bots shared
a machine with 4 cores, so only compare the columns with each other. Each case was measured once, and small differences can be chance.

| 100 players                    | Only Paper    | With PacketEvents | With PacketEvents and Verdict |
|--------------------------------|---------------|-------------------|-------------------------------|
| Close together, CPU            | 2.4 cores     | 2.8 cores         | 2.9 cores                     |
| Close together, memory         | 574 MB        | 681 MB            | 705 MB                        |
| 400 blocks apart, CPU          | 1.5 cores     | 1.4 cores         | 1.7 cores                     |
| 400 blocks apart, memory       | 5.4 GB        | 5.6 GB            | 6.6 GB                        |

Memory is what is still in use after a garbage collection.

A profiler shows how much of the server's CPU time is spent in Verdict's own code, which is more precise than comparing
runs: 3.1% close together and 1.2% apart. On the main thread it is less than 0.5%.

Players who see the same chunks share them in Verdict's memory, so players close together cost almost nothing extra. The
worst case is 100 players who share no chunks at all, at about 10 MB each.
