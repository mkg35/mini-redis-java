# Mini Redis in Pure Java

A lightweight, multi-threaded, Redis-compatible in-memory key-value server written from scratch in pure Java (Java 22) without any frameworks or external libraries.

I built this project to understand what backend frameworks usually hide under the hood: raw TCP sockets, text protocol parsing (RESP), thread pools, and concurrency control under contention.

## Features

- **Pure Java TCP Server:** Built directly on `ServerSocket` (port `6666`, backlog `500`) with zero external dependencies.
- **RESP Protocol Support:** Parses Redis Serialization Protocol (`*`, `$`, `\r\n`) and works directly with the official `redis-cli`.
- **Multi-threaded Request Handling:** Uses a fixed thread pool (`ExecutorService` with 100 worker threads) to handle concurrent client connections.
- **Thread-Safe Storage:** Backed by `ConcurrentHashMap` with immutable `CacheEntry` objects for safe publication across threads.
- **Lazy TTL Expiration:** Supports key expiration via `EXPIRE` and evicts expired entries on access (`GET`, `INCR`, `EXPIRE`).

## Supported Commands

| Command | Syntax | Description |
| :--- | :--- | :--- |
| `PING` | `PING` | Health check; responds with `+PONG`. |
| `COMMAND` | `COMMAND` | Handshake support for `redis-cli` startup. |
| `SET` | `SET <key> <value>` | Stores a string value for the given key. |
| `GET` | `GET <key>` | Retrieves the value, or returns nil (`$-1`) if missing or expired. |
| `DEL` | `DEL <key>` | Deletes a key and returns `:1` if removed, `:0` otherwise. |
| `INCR` | `INCR <key>` | Atomically increments an integer value by 1 (initializes to `1` if missing or expired). |
| `EXPIRE` | `EXPIRE <key> <seconds>` | Sets a TTL in seconds on an existing key (`:1` if set, `:0` if missing/expired). |

## Project Structure

```text
src/main/java/
├── MyServer.java                # Accepts TCP connections and dispatches them to the thread pool
├── ClientHandler.java           # Parses RESP frames, executes commands, and writes responses
├── CacheEntry.java              # Immutable value + expiration timestamp wrapper
├── InvalidCommandException.java # Custom exception for malformed or unknown commands
└── StressTest.java              # Concurrency load generator (100 clients x 100 INCR requests)
```

## Concurrency Experiments & Benchmarks

To see race conditions firsthand and compare Java's concurrency primitives, I wrote `StressTest.java`, which opens **100 concurrent TCP connections**, each sending **100 sequential `INCR` commands** to the same hot key (**10,000 total atomic increments**).

### 1. Comparing Synchronization Strategies

Initial benchmarks (measured while debug `System.out.println` logging was still active in the request loop):

| Approach | Final Count (Expected: 10,000) | Total Time | Notes |
| :--- | :---: | :---: | :--- |
| `synchronized` | 10,000 | 686 ms | Global lock around the increment block |
| `ReentrantLock` (Non-fair) | 10,000 | 790 ms | Explicit global lock |
| `ReentrantLock` (Fair) | 10,000 | 833 ms | Extra overhead from FIFO thread queue ordering |
| `ConcurrentHashMap.compute` | 10,000 | 1008 ms | Per-bucket locking + `CacheEntry` allocation per update |
| `AtomicLong` (`lock-deneyleri` branch) | 10,000 | 666 ms | Lock-free CAS, no object allocation per increment |

### 2. Why `ConcurrentHashMap.compute` Is on `main`

Although `AtomicLong` was the fastest in isolated `INCR` tests, storing counters in a separate map breaks **Single Source of Truth** consistency with `SET`, `DEL`, and `EXPIRE`. I kept the `AtomicLong` experiment on the `lock-deneyleri` branch for reference and used `ConcurrentHashMap.compute` on `main` to keep all commands atomic and consistent on a single data structure.

### 3. Finding a Hidden Bottleneck (`System.out.println`)

Removing debug `System.out.println` calls from `ClientHandler` dropped the `ConcurrentHashMap.compute` benchmark from **1008 ms to 377 ms** (~2.7x faster). Because `PrintStream.println()` uses an internal `synchronized` block, console logging had been silently acting as a global lock across all 100 worker threads.

## How to Run

### Prerequisites
- Java 22
- Maven
- `redis-cli` (optional, for interactive testing)

### Start the Server

```bash
mvn compile
java -cp target/classes MyServer
```

### Connect with `redis-cli`

```bash
redis-cli -p 6666
```

Example session:

```text
127.0.0.1:6666> PING
PONG
127.0.0.1:6666> SET user melih
OK
127.0.0.1:6666> GET user
"melih"
127.0.0.1:6666> INCR visits
(integer) 1
127.0.0.1:6666> EXPIRE visits 30
(integer) 1
```

### Run the Concurrency Stress Test

While `MyServer` is running, open a second terminal and run:

```bash
java -cp target/classes StressTest
```

## Roadmap (v2.0)

- [ ] Implement a custom `HashMap` from scratch (bucket array, chaining, resizing) to replace `ConcurrentHashMap` as a learning exercise.
- [ ] Add **Active Expiration** via a background cleanup thread alongside lazy expiration.
- [ ] Benchmark different concurrency models under 1,000–10,000 connections: Thread-per-Connection vs. Fixed Thread Pool vs. Java Virtual Threads, monitoring memory with VisualVM.