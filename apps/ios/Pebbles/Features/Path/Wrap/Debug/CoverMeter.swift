#if DEBUG
import Darwin
import QuartzCore

/// What the cover's opening costs, for the bench: the longest time between two frames, how many came late, and
/// the most memory. Frames are counted on the main thread: what the screen's own server drops is not seen.
@MainActor
final class CoverMeter: NSObject {
    private var link: CADisplayLink?
    private var last: CFTimeInterval?
    private(set) var longest = 0.0
    private(set) var late = 0
    private(set) var frames = 0
    private(set) var memory = 0.0

    func start() {
        stop()
        (longest, late, frames, memory, last) = (0, 0, 0, Self.footprint(), nil)
        let link = CADisplayLink(target: self, selector: #selector(tick))
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    func stop() {
        link?.invalidate()
        link = nil
    }

    /// The frames so far do not count; the memory does.
    func restartFrames() {
        (longest, late, frames, last) = (0, 0, 0, nil)
    }

    @objc private func tick(_ link: CADisplayLink) {
        if let last {
            let gap = link.timestamp - last
            frames += 1
            longest = max(longest, gap)
            if gap > link.duration * 1.5 { late += 1 }
        }
        last = link.timestamp
        memory = max(memory, Self.footprint())
    }

    /// In megabytes.
    static func footprint() -> Double {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let result = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return result == KERN_SUCCESS ? Double(info.phys_footprint) / 1_048_576 : 0
    }
}
#endif
