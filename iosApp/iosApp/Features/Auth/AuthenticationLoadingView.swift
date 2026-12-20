import SwiftUI

struct AuthenticationLoadingView: View {
    var message: String

    var body: some View {
        LaunchSplashView()
            .accessibilityLabel(message)
            .accessibilityIdentifier("authentication_loading")
    }
}
