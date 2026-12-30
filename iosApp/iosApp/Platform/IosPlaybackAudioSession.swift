import AVFoundation
import UIKit

enum IosPlaybackAudioSession {
    static func activate() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .moviePlayback, options: [])
        try? session.setActive(true)
    }

    static func deactivate() {
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }
}

enum IosPlayerOrientation {
    static func lockPortraitOnPhone() {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }
        guard let scene = UIApplication.shared.connectedScenes.first as? UIWindowScene else { return }
        // iPhone Duo 펼침 등 regular 폭 창에서는 세로 고정을 강제하지 않는다.
        guard scene.traitCollection.horizontalSizeClass == .compact else { return }
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: .portrait)) { _ in }
    }
}
