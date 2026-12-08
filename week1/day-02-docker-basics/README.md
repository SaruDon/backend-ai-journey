# Day 02 — Docker Basics + Postgres in a Container

**Goal:** understand Docker's core ideas, then run a real Postgres database in a container and connect to it from my own machine.

**Files in this folder**

| File | Purpose |
|---|---|
| `README.md` | These notes |
| `docker-compose.yml` | The Postgres setup written as a file (same as the `docker run` command, but repeatable) |
| `connect.py` | Python script that connects to the containerized Postgres from the host |

---

## 1. Why Docker exists

Without Docker, "it works on my machine" is a real problem. Postgres needs the right version, config, ports and install steps, and each project may want a different version.

Docker packages software together with everything it needs, so it runs the same way anywhere. For backend work this means I can start a database, Redis or any other service with one command and delete it just as easily, without installing anything on Windows.

Docker has two parts:
- **CLI**: the `docker ...` commands I type.
- **Daemon (engine)**: the background program that does the work. Docker Desktop runs it. If it isn't running, every command fails with "failed to connect to the docker API".

---

## 2. Image vs container

| | Image | Container |
|---|---|---|
| What is it? | A read-only package: files, software, default start command | A running (or stopped) instance made from an image |
| Analogy | A class, a recipe, an installer | An object, a cooked meal, an installed running app |
| Changes? | Never. It's frozen | Yes, it has a thin writable layer on top |
| How many? | One image | Many containers can come from one image |
| Example | `postgres:16` | `pg`, the one I start |

Key points:
- **Image names look like `name:tag`.** `postgres:16` means the Postgres image, version 16. With no tag Docker uses `latest`, which is risky because it changes over time, so always pin a version.
- **Images are built from layers.** Docker downloads and caches each layer, and images share layers.
- **A container is ephemeral.** Everything written inside it lives in its writable layer, and that layer is deleted when the container is deleted. Section 6 covers how to keep data safely.

---

## 3. The commands, one by one

### `docker pull postgres:16`
Downloads an image from Docker Hub (the public image library) to my machine. It's optional, because `docker run` pulls automatically if the image is missing.

### `docker images`
Lists the images I have locally, with name, tag and size.

### `docker run` (create and start)
The most important command. It creates a new container from an image and starts it. Flags I use:

| Flag | Meaning |
|---|---|
| `-d` | **Detached**: run in the background and give me my terminal back |
| `--name pg` | Give the container a name, so I don't have to use the random ID |
| `-e KEY=value` | Set an **environment variable** inside the container |
| `-p host:container` | **Port mapping** (section 5) |
| `-v name:/path` | Mount a **volume** (section 6) |
| `--rm` | Automatically delete the container when it stops (good for throwaway tests) |

### `docker ps`
Lists **running** containers. Useful columns are STATUS (is it up?), PORTS (the mappings) and NAMES.
`docker ps -a` lists **all** containers, including stopped and crashed ones. If something "disappeared", check `-a`.

### `docker logs pg`
Shows what the container's main process printed (stdout/stderr). This is the first place to look when something breaks. `docker logs -f pg` follows the log live (Ctrl+C to stop following; the container keeps running).

### `docker exec -it pg <command>`
Runs a **new command inside an already-running container**. It does not create a container.
- `-i` keeps input open and `-t` gives me a terminal, so together they make an interactive session.
- `docker exec -it pg bash` gives me a shell inside the container.
- `docker exec -it pg psql -U app -d appdb` opens the Postgres prompt.

### `docker stop pg` / `docker start pg`
`stop` shuts the container down gracefully, like powering off a computer. The container still exists, along with its data. `start` brings the same container back.

### `docker rm pg`
Deletes a **stopped** container. `docker rm -f pg` force-deletes even a running one. The writable layer is destroyed, but **volumes survive**.

### `docker rmi postgres:16`
Deletes an image (only possible once no container uses it).

### `docker volume ls` / `docker volume rm pgdata`
Lists volumes / deletes one. **Deleting a volume permanently deletes its data.**

### Lifecycle at a glance
```
image --run--> container (running) --stop--> container (stopped) --rm--> gone
                    ^                              |
                    +------------ start -----------+
```

---

## 4. Environment variables (`-e`)

An environment variable is a named setting handed to a program when it starts. The official Postgres image reads these on its **first start** to set itself up:

| Variable | Effect |
|---|---|
| `POSTGRES_USER=app` | Creates a database user called `app` |
| `POSTGRES_PASSWORD=secret` | Sets that user's password (**required**) |
| `POSTGRES_DB=appdb` | Creates a database called `appdb` |

---

## 5. Port mapping (`-p host:container`)

A container is isolated and has its own private network. Postgres listens on port 5432 *inside* the container, but my Windows machine can't see that port.

`-p 5432:5432` creates a tunnel: **anything sent to port 5432 on my machine is forwarded to port 5432 inside the container.**

```
Python on Windows --> localhost:5432 --> [Docker forward] --> container port 5432 --> Postgres
```

- The left number is the **host** port (my machine) and the right number is the **container** port. The order matters.
- The two don't have to match. `-p 5433:5432` means I connect to `localhost:5433`, while Postgres still listens on 5432 inside.
- **Use a different host port if 5432 is taken**, for example by a Postgres already installed on Windows. Two programs can't share one host port. A "wrong password" error from a container you thought was running is often this problem.
- Without `-p`, the container works but is unreachable from outside.

---

## 6. Volumes (keeping data)

Because deleting a container deletes its writable layer, a database inside a container would lose everything on `docker rm`. A **volume** is storage managed by Docker that lives *outside* any container's lifecycle and is plugged into a folder inside the container.

`-v pgdata:/var/lib/postgresql/data` means: "mount the volume `pgdata` at the folder where Postgres keeps its files."

Two kinds:

| Type | Syntax | Use for |
|---|---|---|
| **Named volume** | `-v pgdata:/var/lib/postgresql/data` | Database data. Docker manages where it's stored |
| **Bind mount** | `-v C:\path\to\folder:/app` | Sharing a host folder with the container (source code, init scripts) |

How it plays out:
1. First run: the volume is empty, so Postgres initializes a fresh database in it.
2. I delete the container: the volume stays.
3. I run a new container with the same `-v`: Postgres finds the existing files and reuses my data.

---

## 7. Running Postgres: the full command

```powershell
docker run -d --name pg -e POSTGRES_USER=app -e POSTGRES_PASSWORD=secret -e POSTGRES_DB=appdb -p 5432:5432 -v pgdata:/var/lib/postgresql/data postgres:16
```

Reading it in plain English: *"Start a container in the background, call it `pg`, create user `app` with password `secret` and database `appdb`, forward my port 5432 to it, store its data in the volume `pgdata`, and use the `postgres:16` image."*

(In bash you can split it across lines with `\`. In PowerShell use a backtick `` ` ``, or keep it on one line.)

### Checking it
```powershell
docker ps            # STATUS "Up", PORTS shows 0.0.0.0:5432->5432/tcp
docker logs pg       # wait for: "database system is ready to accept connections"
```
That ready message appears **twice** on the very first start (Postgres runs a temporary server to initialize, then restarts). Wait for the second one.

### Using it from inside the container
```powershell
docker exec -it pg psql -U app -d appdb
```
```sql
\l                                          -- list databases
create table notes (id serial primary key, text text);
insert into notes (text) values ('hello docker');
select * from notes;
\q                                          -- quit
```

---

## 8. Connecting from my machine

The database runs in a container, but my code runs on Windows, outside Docker. It reaches Postgres through the mapped port.

**Connection string (DSN):**
```
postgresql://app:secret@localhost:5432/appdb
        user ^   ^password  ^host   ^port  ^database
```

**With the Python script:**
```powershell
pip install "psycopg[binary]"
python connect.py
```
`connect.py` connects, prints the Postgres version, creates a `visits` table if needed, inserts one row and prints the total. Running it again increases the count by one.

To use a different port or credentials, set the `DATABASE_URL` environment variable instead of editing the code:
```powershell
$env:DATABASE_URL = "postgresql://app:secret@localhost:5433/appdb"
```

---

## 9. Proving the volume works

```powershell
python connect.py          # visits so far: 1  (or more)
docker rm -f pg            # destroy the container
docker ps -a               # pg is gone
docker volume ls           # but pgdata is still there
# re-run the same docker run command from section 7
python connect.py          # the count CONTINUES, so the data survived
```
In the second start's logs, Postgres says it is skipping initialization because the data folder already has a database.

---

## 10. Docker Compose (the same thing as a file)

Long `docker run` commands are hard to remember and share. `docker-compose.yml` describes the setup as a file I can commit to git:

```yaml
services:
  db:                        # a service (one container). "db" is also its network hostname
    image: postgres:16       # which image
    container_name: pg       # same as --name
    environment:             # same as the -e flags
      POSTGRES_USER: app
      POSTGRES_PASSWORD: secret
      POSTGRES_DB: appdb
    ports:
      - "5432:5432"          # same as -p
    volumes:
      - pgdata:/var/lib/postgresql/data   # same as -v

volumes:
  pgdata:                    # declares the named volume
```

| Command | Effect |
|---|---|
| `docker compose up -d` | Create and start everything in the file |
| `docker compose ps` | Status of this project's containers |
| `docker compose logs -f` | Follow the logs |
| `docker compose down` | Stop and remove the containers (**keeps** volumes) |
| `docker compose down -v` | Same, and **also deletes the volumes** (data lost) |

Why it matters: later my API, Postgres, Redis and so on go into one file and start with one command. Use either `docker run` **or** compose for the same container, not both, because the name `pg` and port 5432 would clash.

---

## 11. Cleanup

```powershell
docker rm -f pg            # remove the container
docker volume rm pgdata    # remove the data (permanent!)
docker rmi postgres:16     # remove the image (frees ~400 MB)
docker system df           # see how much disk Docker uses
```

---

## 12. Gotchas I should remember

1. **`POSTGRES_*` variables only work on first initialization**, when the data folder is empty. If a volume already exists, changing the password in the command or compose file does nothing. To reset, delete the volume.
2. **`localhost` depends on where the code runs.** On my machine it means my machine. Inside a container it means that container itself. When my API later runs in its own container, it will reach the database at host `db` (the compose service name), not `localhost`.
3. **Port already in use**: change the host side of `-p` (for example `5433:5432`) and update the DSN.
4. **`docker rm` does not delete volumes.** That's the point, but it also means old volumes pile up, so check `docker volume ls` occasionally.
5. **Don't use `latest`.** Pin versions (`postgres:16`) so builds don't change unexpectedly.
6. **Passwords here are throwaway dev values.** Never commit real credentials.

---

## 13. Quick cheat sheet

| I want to... | Command |
|---|---|
| Start Postgres | `docker compose up -d` |
| See what's running | `docker ps` |
| See why it broke | `docker logs pg` |
| Get a SQL prompt | `docker exec -it pg psql -U app -d appdb` |
| Pause it | `docker stop pg` |
| Resume it | `docker start pg` |
| Destroy container, keep data | `docker rm -f pg` |
| Destroy the data too | `docker volume rm pgdata` |

## Self-check questions
1. What's the difference between an image and a container?
2. Why did my data survive `docker rm`?
3. In `-p 5433:5432`, which number is my machine and which is the container?
4. Why can't a container I've never mapped a port for be reached from Windows?
5. Why won't changing `POSTGRES_PASSWORD` fix a forgotten password once a volume exists?
