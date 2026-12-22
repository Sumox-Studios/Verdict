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

## Depth Mask

Measured on Paper 26.2 with an Intel Xeon at 2.3 GHz. The server and the bots shared 4 cores and 15 GB. The players walk
400 blocks apart above the limit at view distance 10, which is the worst case because nobody shares chunks. "Off" is
Verdict without Depth Mask. Each case was measured once.

| Players far apart       | 50, off   | 50, on    | 100, off  | 100, on   |
|-------------------------|-----------|-----------|-----------|-----------|
| CPU                     | 1.2 cores | 2.4 cores | 1.6 cores | 3.1 cores |
| Memory                  | 3.4 GB    | 3.8 GB    | 6.5 GB    | 7.2 GB    |
| Traffic, not compressed | 15 MB/s   | 15 MB/s   | 33 MB/s   | 21 MB/s   |
| Average tick, last 10 s | 52 ms     | 51 ms     | 145 ms    | 234 ms    |

A tick should take less than 50 ms, so with 100 players this machine is overloaded even without Depth Mask. There, Depth
Mask makes ticks slower too, because its threads and the bots compete with the server for the same 4 cores. Fewer chunks
were sent in the same time, which is also why the traffic is lower.

The next run has 200 players in groups of ten, which is closer to a real server. The locator bar is off here, because
with 200 moving players it freezes this server, also without Depth Mask. Don't compare it with the table above.

| 200 players in groups   | Off       | On        |
|-------------------------|-----------|-----------|
| CPU                     | 1.3 cores | 3.1 cores |
| Memory                  | 1.9 GB    | 2.1 GB    |
| Traffic, not compressed | 64 MB/s   | 46 MB/s   |
| Average tick, last 10 s | 39 ms     | 51 ms     |

Most of the extra CPU time goes to looking for openings. That happens on separate threads, one for every four cores. The
rest is rewriting chunks on the network threads. A search takes 6 to 11 ms. Verdict takes about 1% of the main thread's
time, so ticks get slower because everything shares 4 cores.

**Everyone goes underground at the same moment.** The whole view distance is about 1900 sections per player, and
`sections-per-tick` limits how many are sent. The closest ones always go first, and the ones around the player don't wait
for the limit.

| Players going down at once | Average until everything is there | Slowest                                |
|----------------------------|-----------------------------------|----------------------------------------|
| 1                          | 2.8 s                             | 2.8 s                                  |
| 50                         | 7.5 s                             | 11.8 s                                 |
| 100                        | over 17.5 s                       | over 27 s, 42 players weren't done yet |
| 200 in groups              | 25 s                              | 44 s                                   |

Revealing everything costs about 7 MB per player before compression.
