import ManagedSettings
import UserNotifications

/// Handles the shield's buttons. iOS doesn't let a shield open another app directly,
/// so "Study now" posts a notification that opens the study app when tapped.
class DSShieldAction: ShieldActionDelegate {
    override func handle(action: ShieldAction, for application: ApplicationToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        respond(action, completionHandler)
    }
    override func handle(action: ShieldAction, for webDomain: WebDomainToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        respond(action, completionHandler)
    }
    override func handle(action: ShieldAction, for category: ActivityCategoryToken, completionHandler: @escaping (ShieldActionResponse) -> Void) {
        respond(action, completionHandler)
    }

    private func respond(_ action: ShieldAction, _ done: @escaping (ShieldActionResponse) -> Void) {
        guard action == .primaryButtonPressed else { done(.close); return }
        let c = UNMutableNotificationContent()
        c.title = "Tap to study"
        c.body = Prefs.mode == .breaks ? "Answer your practice questions to unlock your apps."
                                       : "Answer questions to earn screen time."
        c.sound = .default
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "study", content: c, trigger: nil)) { _ in
            done(.close)
        }
    }
}
