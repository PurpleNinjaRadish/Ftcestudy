import DeviceActivity
import Foundation

/// Runs in the background when iOS reports usage. Locks the apps when earned time runs out
/// (credits) or when a practice break is due (breaks).
class DSMonitor: DeviceActivityMonitor {
    override func intervalDidStart(for activity: DeviceActivityName) {
        super.intervalDidStart(for: activity)
        guard Prefs.blockerOn else { return }
        if activity == Monitor.daily {
            Prefs.newDayIfNeeded()
            if Prefs.mode == .credits && Prefs.unlocked == 0 { Shield.lock() }
        }
    }

    override func eventDidReachThreshold(_ event: DeviceActivityEvent.Name, activity: DeviceActivityName) {
        super.eventDidReachThreshold(event, activity: activity)
        guard Prefs.blockerOn else { return }
        // Some iOS versions fire thresholds right after monitoring starts. Ignore those.
        if Date().timeIntervalSince1970 - Prefs.windowStart < 45 { return }
        switch event.rawValue {
        case "credit":
            Prefs.unlocked = 0
            Shield.lock()
        case "break":
            Prefs.owed = min(Prefs.maxOwed, Prefs.owed + Prefs.breakQuestions)
            Shield.lock()
        default: break
        }
    }

    override func intervalDidEnd(for activity: DeviceActivityName) {
        super.intervalDidEnd(for: activity)
        if activity.rawValue.hasPrefix("credit-") && Prefs.mode == .credits {
            Prefs.unlocked = 0
            Shield.lock()
        }
    }
}
