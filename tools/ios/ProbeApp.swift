// OpenGGF #1333. Use the same entry point on a signed phone and in Simulator.
import Foundation
import SwiftUI

// Create, use and tear down the isolate on a single worker. Never block the UI during boot.
private func checkEngine(in directory: String, cartridge: String?, rewind: Bool) async -> Int32 {
    await withCheckedContinuation { continuation in
        let worker = Thread {
            let result = directory.withCString { root in
                guard let cartridge else { return run_probe(root, nil, 0) }
                return cartridge.withCString { run_probe(root, $0, rewind ? 1 : 0) }
            }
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
                #if targetEnvironment(simulator)
                // simctl passes an existing path on this Mac, never the file contents.
                let env = ProcessInfo.processInfo.environment
                let cartridge = env["OPENGGF_EHZ_IMAGE"]
                let rewind = env["OPENGGF_EHZ_REWIND"] == "1"
                #else
                let cartridge: String? = nil
                let rewind = false
                #endif
                let mode = cartridge == nil ? "probe" : (rewind ? "rewind" : "plain")
                let output = cartridge == nil ? directory : directory.appendingPathComponent(mode)
                let code = await checkEngine(in: output.path, cartridge: cartridge, rewind: rewind)
                switch code {
                case 0 where cartridge != nil: status = "PASS · 3,600 frames and teardown"
                case 0: status = engine ? "PASS · engine startup, 3 checks and teardown" : "PASS · 3 calls and teardown"
                case 1: status = "FAIL · isolate creation"
                case 2: status = "FAIL · result differs from JVM"
                case 4: status = "FAIL · engine startup"
                case 5: status = "FAIL · expected Sonic 2 World REV01"
                case 6: status = "FAIL · headless benchmark"
                default: status = "FAIL · isolate teardown"
                }
                #if targetEnvironment(simulator)
                // The check creates a fresh simulator. Write only after isolate teardown.
                let result = directory.appendingPathComponent(mode + "-result")
                do {
                    let prefix = cartridge == nil ? (engine ? "engine " : "") : mode + " "
                    let outcome = prefix + String(code)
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
