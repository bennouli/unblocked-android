// Finds where a screen recording changes, so only the transitions need a close look.
// Usage: swift changes.swift <video.mp4> [step seconds, default 0.05] [threshold, default 0.0015]
// Prints one line per stretch of change: start and end time, and the largest frame-to-frame difference in it.
import AVFoundation
import AppKit

let args = CommandLine.arguments
guard args.count > 1 else {
    print("usage: swift changes.swift <video.mp4> [step] [threshold]")
    exit(1)
}
let asset = AVURLAsset(url: URL(fileURLWithPath: args[1]))
let duration = CMTimeGetSeconds(asset.duration)
let step = args.count > 2 ? Double(args[2]) ?? 0.05 : 0.05
let threshold = args.count > 3 ? Double(args[3]) ?? 0.0015 : 0.0015

let generator = AVAssetImageGenerator(asset: asset)
generator.appliesPreferredTrackTransform = true
generator.requestedTimeToleranceBefore = .zero
generator.requestedTimeToleranceAfter = .zero
generator.maximumSize = CGSize(width: 90, height: 200)

/// The frame as grey levels, small enough to compare quickly.
func pixels(at time: Double) -> [UInt8]? {
    guard let image = try? generator.copyCGImage(at: CMTime(seconds: time, preferredTimescale: 600), actualTime: nil) else { return nil }
    let width = image.width, height = image.height
    var data = [UInt8](repeating: 0, count: width * height)
    let context = CGContext(data: &data, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width,
                            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)
    context?.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
    return data
}

print(String(format: "duration %.2f s", duration))
var previous: [UInt8]?
var stretch: (start: Double, end: Double, peak: Double)?
var time = 0.0
while time < duration {
    if let current = pixels(at: time) {
        if let previous, previous.count == current.count {
            let sum = zip(previous, current).reduce(0) { $0 + abs(Int($1.0) - Int($1.1)) }
            let difference = Double(sum) / Double(current.count) / 255
            if difference > threshold {
                if let open = stretch, time - open.end <= step * 3 {
                    stretch = (open.start, time, max(open.peak, difference))
                } else {
                    if let open = stretch { print(String(format: "%.2f–%.2f s  peak %.3f", open.start - step, open.end, open.peak)) }
                    stretch = (time, time, difference)
                }
            }
        }
        previous = current
    }
    time += step
}
if let open = stretch { print(String(format: "%.2f–%.2f s  peak %.3f", open.start - step, open.end, open.peak)) }
