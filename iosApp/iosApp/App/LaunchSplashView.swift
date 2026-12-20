import SwiftUI

/// 벡터 기반 단일 커스텀 스플래시 화면 (Android와 동일한 K+ 로고·등장 애니메이션)
struct LaunchSplashView: View {
    private static let splashIconDiameter: CGFloat = 96

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var playEntrance: Bool = true

    var onEntranceFinished: () -> Void = {}
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        ZStack {
            KlasTheme.background.ignoresSafeArea()
            SplashMark(
                dark: scheme == .dark,
                animate: playEntrance && !reduceMotion,
                finished: onEntranceFinished
            )
            .frame(width: Self.splashIconDiameter, height: Self.splashIconDiameter)
            .accessibilityElement()
            .accessibilityLabel("KLAS+")
            .accessibilityIdentifier("launch_splash_logo")
        }
        .ignoresSafeArea()
    }
}

// 초기화 중 메인 스레드가 바빠도 세 단계 색상 전환은 렌더 서버에서 연속으로 실행한다.
private struct SplashMark: UIViewRepresentable {
    let dark: Bool
    let animate: Bool
    let finished: () -> Void

    func makeUIView(context: Context) -> MarkView { MarkView() }

    func updateUIView(_ view: MarkView, context: Context) {
        view.configure(dark: dark, animate: animate, finished: finished)
    }

    final class MarkView: UIView {
        private let k = CAShapeLayer()
        private let plus = CAShapeLayer()
        private let tip = CAShapeLayer()
        private var started = false
        private var completion: (() -> Void)?

        func configure(dark: Bool, animate: Bool, finished: @escaping () -> Void) {
            let brand = UIColor(Color(hex: dark ? 0xA22B3D : 0x8B2232))
            let coral = UIColor(Color(hex: dark ? 0xE3838B : 0xD97A82))
            CATransaction.begin()
            CATransaction.setDisableActions(true)
            defer { CATransaction.commit() }
            k.fillColor = brand.cgColor
            plus.strokeColor = brand.cgColor
            tip.strokeColor = coral.cgColor
            if !started {
                completion = finished
                for part in [k, plus, tip] {
                    layer.addSublayer(part)
                    if part !== k {
                        part.fillColor = nil
                        part.lineCap = .round
                    }
                }
            }
            if !animate {
                started = true
                for part in [k, plus, tip] { part.removeAllAnimations() }
                DispatchQueue.main.async { [weak self] in self?.finish() }
            }
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            guard !bounds.isEmpty else { return }
            k.path = SplashKShape().path(in: bounds).cgPath
            plus.path = SplashPlusArmsShape().path(in: bounds).cgPath
            tip.path = SplashPlusDotShape().path(in: bounds).cgPath
            plus.lineWidth = bounds.width * 11 / 120
            tip.lineWidth = plus.lineWidth
            guard !started else { return }
            started = true
            let dark = traitCollection.userInterfaceStyle == .dark
            let muted = UIColor(white: dark ? 0.8 : 1.0 / 3, alpha: 0.4)
            let mutedPlus = UIColor(Color(hex: dark ? 0x656464 : 0xBBB7B6))
            CATransaction.begin()
            CATransaction.setCompletionBlock { [weak self] in self?.finish() }
            let start = layer.convertTime(CACurrentMediaTime(), from: nil)
            for (part, offset, duration) in [(k, 0.0, 0.44), (plus, 0.22, 0.38), (tip, 0.42, 0.34)] {
                let isK = part === k
                let color = CABasicAnimation(keyPath: isK ? "fillColor" : "strokeColor")
                color.fromValue = (isK ? muted : mutedPlus).cgColor
                color.toValue = isK ? part.fillColor : part.strokeColor
                color.beginTime = start + offset
                color.duration = duration
                color.fillMode = .backwards
                color.timingFunction = CAMediaTimingFunction(controlPoints: 0.33, 0, 0.67, 1)
                part.add(color, forKey: "color")
            }
            CATransaction.commit()
        }

        private func finish() {
            completion?()
            completion = nil
        }
    }
}

private struct SplashKShape: Shape {
    func path(in rect: CGRect) -> Path {
        let unit = min(rect.width, rect.height) / 120.0
        var path = Path()
        path.move(to: CGPoint(x: 8.25 * unit, y: 14 * unit))
        path.addLine(to: CGPoint(x: 99.55 * unit, y: 14 * unit))
        path.addLine(to: CGPoint(x: 54 * unit, y: 60 * unit))
        path.addLine(to: CGPoint(x: 99.55 * unit, y: 106 * unit))
        path.addLine(to: CGPoint(x: 8.25 * unit, y: 106 * unit))
        path.closeSubpath()
        return path
    }
}

private struct SplashPlusArmsShape: Shape {
    func path(in rect: CGRect) -> Path {
        let unit = min(rect.width, rect.height) / 120.0
        var path = Path()
        path.move(to: CGPoint(x: 87.5 * unit, y: 46.5 * unit))
        path.addLine(to: CGPoint(x: 87.5 * unit, y: 73.5 * unit))
        path.move(to: CGPoint(x: 74 * unit, y: 60 * unit))
        path.addLine(to: CGPoint(x: 87.5 * unit, y: 60 * unit))
        return path
    }
}

private struct SplashPlusDotShape: Shape {
    func path(in rect: CGRect) -> Path {
        let unit = min(rect.width, rect.height) / 120.0
        var path = Path()
        path.move(to: CGPoint(x: 91 * unit, y: 60 * unit))
        path.addLine(to: CGPoint(x: 101 * unit, y: 60 * unit))
        return path
    }
}
