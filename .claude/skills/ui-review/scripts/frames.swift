// Extracts frames from a recording. Usage: swift frames.swift <video.mp4> <out dir> <step seconds> [start] [end]
// Files are named f<index>_<seconds>.jpg.
import AVFoundation
import AppKit
let url = URL(fileURLWithPath: CommandLine.arguments[1])
let out = CommandLine.arguments[2]
let asset = AVURLAsset(url: url)
let dur = CMTimeGetSeconds(asset.duration)
print("duration", dur)
let gen = AVAssetImageGenerator(asset: asset)
gen.appliesPreferredTrackTransform = true
gen.requestedTimeToleranceBefore = .zero
gen.requestedTimeToleranceAfter = .zero
gen.maximumSize = CGSize(width: 400, height: 900)
let step = Double(CommandLine.arguments[3]) ?? 0.25
let start = Double(CommandLine.arguments.count > 4 ? CommandLine.arguments[4] : "0") ?? 0
let end = Double(CommandLine.arguments.count > 5 ? CommandLine.arguments[5] : "\(dur)") ?? dur
var t = start; var i = 0
while t < min(end, dur) {
    if let cg = try? gen.copyCGImage(at: CMTime(seconds: t, preferredTimescale: 600), actualTime: nil) {
        let rep = NSBitmapImageRep(cgImage: cg)
        let data = rep.representation(using: .jpeg, properties: [.compressionFactor: 0.6])!
        try! data.write(to: URL(fileURLWithPath: String(format: "%@/f%03d_%.2f.jpg", out, i, t)))
    }
    t += step; i += 1
}
