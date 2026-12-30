// OpenGGF #1333. Use the same entry point on a signed phone and in Simulator.
import Foundation
import SwiftUI

// Create, use and tear down the isolate on a single worker. Never block the UI during boot.
private func checkEngine(in directory: String) async -> Int32 {
    await withCheckedContinuation { continuation in
        let worker = Thread {
            let result = directory.withCString { run_probe($0) }
            continuation.resume(returning: result)
        }
        worker.stackSize = 4 * 1024 * 1024
        worker.start()
    }
}

@main
struct ProbeApp: App {
    @State private var status = "Running…"
    @State private var started = false

    var body: some Scene {
        WindowGroup {
            VStack(spacing: 18) {
                Text("OpenGGF").font(.largeTitle.bold())
                Text("GraalVM Community · ARM64")
                Text(status).font(.headline.monospaced())
                Text(ProcessInfo.processInfo.operatingSystemVersionString)
                    .font(.caption).foregroundColor(.secondary)
            }
            .padding()
            .task {
                guard !started else { return }
                started = true
                let engine = probe_has_engine() != 0
                let directory = FileManager.default.temporaryDirectory
                let code = await checkEngine(in: directory.path)
                switch code {
                case 0: status = engine ? "PASS · engine startup, 3 checks and teardown" : "PASS · 3 calls and teardown"
                case 1: status = "FAIL · isolate creation"
                case 2: status = "FAIL · result differs from JVM"
                case 4: status = "FAIL · engine startup"
                default: status = "FAIL · isolate teardown"
                }
                #if targetEnvironment(simulator)
                // The check creates a fresh simulator. Write only after isolate teardown.
                let result = directory.appendingPathComponent("probe-result")
                do {
                    let outcome = (engine ? "engine " : "") + String(code)
                    try outcome.write(to: result, atomically: true, encoding: .utf8)
                } catch {
                    status = "Result write failed · \(error)"
                    print(status)
                }
                #endif
            }
        }
    }
}
