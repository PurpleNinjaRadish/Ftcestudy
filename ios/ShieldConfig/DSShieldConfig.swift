import ManagedSettings
import ManagedSettingsUI
import UIKit

/// The screen iOS shows on top of a locked app.
class DSShieldConfig: ShieldConfigurationDataSource {
    override func configuration(shielding application: Application) -> ShieldConfiguration { make() }
    override func configuration(shielding application: Application, in category: ActivityCategory) -> ShieldConfiguration { make() }
    override func configuration(shielding webDomain: WebDomain) -> ShieldConfiguration { make() }
    override func configuration(shielding webDomain: WebDomain, in category: ActivityCategory) -> ShieldConfiguration { make() }

    private func make() -> ShieldConfiguration {
        let subtitle: String
        if Prefs.mode == .breaks {
            let n = max(1, Prefs.owed)
            subtitle = "Answer \(n) question\(n == 1 ? "" : "s") in \(Flavor.appName) to unlock."
        } else if Prefs.bank > 0 {
            subtitle = "You have \(Prefs.bank) min banked. Open \(Flavor.appName) to use it."
        } else {
            subtitle = "Out of screen time. Each correct answer earns \(Prefs.minutesPerCorrect) min."
        }
        return ShieldConfiguration(
            backgroundBlurStyle: .systemUltraThinMaterialDark,
            backgroundColor: UIColor(red: 0.05, green: 0.23, blue: 0.27, alpha: 1),
            icon: UIImage(systemName: "star.fill"),
            title: ShieldConfiguration.Label(text: "Study time", color: .white),
            subtitle: ShieldConfiguration.Label(text: subtitle, color: UIColor(white: 0.88, alpha: 1)),
            primaryButtonLabel: ShieldConfiguration.Label(text: "Study now", color: .white),
            primaryButtonBackgroundColor: UIColor(red: 1, green: 0.42, blue: 0.29, alpha: 1),
            secondaryButtonLabel: ShieldConfiguration.Label(text: "Close", color: .white)
        )
    }
}
