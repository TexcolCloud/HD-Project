import fs from "node:fs";
import net from "node:net";

const arg = process.argv[2] || "{}";
const config = JSON.parse(
  arg.trim().startsWith("{") ? arg : fs.readFileSync(arg, "utf8"),
);
const pidFile = config.pidFile;
const mappings = config.mappings || [];
const servers = [];

function bindMapping({ listenHost, listenPort, targetHost, targetPort }) {
  return new Promise((resolve, reject) => {
    const server = net.createServer((client) => {
      client.setNoDelay(true);
      const upstream = net.connect(targetPort, targetHost, () => {
        upstream.setNoDelay(true);
      });
      client.pipe(upstream);
      upstream.pipe(client);
      client.on("error", () => upstream.destroy());
      upstream.on("error", () => client.destroy());
      client.on("close", () => upstream.destroy());
      upstream.on("close", () => client.destroy());
    });
    const onStartupError = (err) => {
      reject(
        new Error(
          `[lan-relay] Failed to bind ${listenHost}:${listenPort} -> ${err.message}`,
        ),
      );
    };
    server.once("error", onStartupError);
    server.listen(listenPort, listenHost, () => {
      server.removeListener("error", onStartupError);
      server.on("error", (err) => {
        console.error(
          `[lan-relay] Runtime error on ${listenHost}:${listenPort} -> ${err.message}`,
        );
      });
      servers.push(server);
      resolve(
        `[lan-relay] Listening on ${listenHost}:${listenPort} -> ${targetHost}:${targetPort}`,
      );
    });
  });
}

function shutdown(exitCode = 0) {
  for (const s of servers) {
    try {
      s.close();
    } catch {}
  }
  if (pidFile && fs.existsSync(pidFile)) {
    try {
      if (fs.readFileSync(pidFile, "utf8").trim() === String(process.pid)) {
        fs.unlinkSync(pidFile);
      }
    } catch {}
  }
  process.exit(exitCode);
}

process.on("SIGINT", () => shutdown(0));
process.on("SIGTERM", () => shutdown(0));

try {
  const logs = await Promise.all(mappings.map(bindMapping));
  if (pidFile) {
    fs.writeFileSync(pidFile, String(process.pid), "utf8");
  }
  for (const line of logs) {
    console.log(line);
  }
} catch (err) {
  console.error(err.message || String(err));
  shutdown(1);
}
