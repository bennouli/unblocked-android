// Puts up to 12 frames side by side, each labelled with its file name. Usage: swift sheet.swift <out.jpg> <frame.jpg>...
import AppKit
// More makes the sheet too large to read.
let files = Array(CommandLine.arguments.dropFirst(2).prefix(12))
let out = CommandLine.arguments[1]
let imgs = files.compactMap { NSImage(contentsOfFile: $0) }
let w = imgs[0].size.width, h = imgs[0].size.height
let cols = min(6, imgs.count), rows = (imgs.count + cols - 1) / cols
let sheet = NSImage(size: NSSize(width: w * CGFloat(cols), height: h * CGFloat(rows)))
sheet.lockFocus()
for (i, img) in imgs.enumerated() {
    let c = i % cols, r = i / cols
    img.draw(in: NSRect(x: CGFloat(c) * w, y: CGFloat(rows - 1 - r) * h, width: w, height: h))
    let label = NSString(string: (files[i] as NSString).lastPathComponent)
    label.draw(at: NSPoint(x: CGFloat(c) * w + 4, y: CGFloat(rows - 1 - r) * h + 4), withAttributes: [.font: NSFont.boldSystemFont(ofSize: 18), .foregroundColor: NSColor.red])
}
sheet.unlockFocus()
let rep = NSBitmapImageRep(data: sheet.tiffRepresentation!)!
try! rep.representation(using: .jpeg, properties: [.compressionFactor: 0.6])!.write(to: URL(fileURLWithPath: out))
