// OpenGGF #1333. Use the same entry point on a signed phone and in Simulator.
import Foundation
import SwiftUI

@main
struct ProbeApp: App {
    @State private var status = "Running…"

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
                let code = run_probe()
                switch code {
                case 0: status = "PASS · 3 calls and teardown"
                case 1: status = "FAIL · isolate creation"
                case 2: status = "FAIL · result differs from JVM"
                default: status = "FAIL · isolate teardown"
                }
                #if targetEnvironment(simulator)
                // The check creates a fresh simulator. Write only after isolate teardown.
                let result = FileManager.default.temporaryDirectory.appendingPathComponent("probe-result")
                do {
                    try String(code).write(to: result, atomically: true, encoding: .utf8)
                } catch {
                    status = "Result write failed · \(error)"
                    print(status)
                }
                #endif
            }
        }
    }
}
