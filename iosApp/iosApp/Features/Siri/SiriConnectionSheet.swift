import FoundationModels
import SwiftUI

enum SiriAcademicAvailability {
    static var intelligenceAvailable: Bool {
        guard #available(iOS 26.0, *) else { return false }
        return isAvailable(SystemLanguageModel.default.availability)
    }

    @available(iOS 26.0, *)
    static func isAvailable(_ availability: SystemLanguageModel.Availability) -> Bool {
        if case .available = availability { return true }
        return false
    }

    static var calendarContextAvailable: Bool {
        guard #available(iOS 27.0, *) else { return false }
        return intelligenceAvailable
    }
}

struct SiriConnectionSheet: View {
    enum Mode: Identifiable {
        case connected, guide
        var id: Self { self }
    }

    var mode: Mode = .connected

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var start = Date.now

    static func examples(calendarContext: Bool) -> [String] {
        if calendarContext {
            return ["Siri야, 다음 수업 뭐야?", "Siri야, 기말고사 언제야?", "Siri야, 클라스 플러스에서 남은 할 일 알려줘"]
        }
        return [
            "Siri야, 클라스 플러스 다음 수업 뭐야?",
            "Siri야, 클라스 플러스 오늘 학교 일정 보여줘",
            "Siri야, 클라스 플러스에서 남은 할 일 알려줘"
        ]
    }

    var body: some View {
        let supportsCalendarContext = SiriAcademicAvailability.calendarContextAvailable
        return GeometryReader { geometry in
        ScrollView {
            VStack(spacing: 0) {
                TimelineView(.animation(minimumInterval: 1 / 30, paused: reduceMotion)) { clock in
                    SiriLight(time: reduceMotion ? 3.4 : max(0, clock.date.timeIntervalSince(start)))
                }
                .frame(maxWidth: 500)
                .frame(height: 208)
                .accessibilityHidden(true)
                .onTapGesture { if !reduceMotion { start = .now } }
                Spacer(minLength: 20)
                VStack(spacing: 12) {
                    Text(mode == .connected ? "Siri와 연결했어요" : "Siri에게 이렇게 물어보세요")
                        .font(.title.bold())
                        .tracking(-0.7)
                        .accessibilityAddTraits(.isHeader)
                    Text(SiriAcademicAvailability.intelligenceAvailable
                         ? "Apple Intelligence와 Siri로 시간표, 학사일정, 할 일을 확인해 보세요."
                         : "Siri와 단축어로 시간표, 학사일정, 할 일을 확인해 보세요.")
                        .font(.body)
                        .foregroundStyle(.white.opacity(0.68))
                        .lineSpacing(3)
                }
                VStack(spacing: 14) {
                    ForEach(Self.examples(calendarContext: supportsCalendarContext), id: \.self) { phrase in
                        Text("“\(phrase)”")
                            .font(.body.weight(.medium))
                            .foregroundStyle(.white.opacity(0.96))
                    }
                    if supportsCalendarContext {
                        Text("Siri가 알아듣지 못하면 ‘클라스 플러스에서’를 붙여 말해 보세요.")
                            .font(.footnote)
                            .foregroundStyle(.white.opacity(0.68))
                    }
                }
                .padding(.top, 26)
                Spacer(minLength: 20)
            }
            .padding(.horizontal, 20)
            .frame(maxWidth: .infinity)
            .multilineTextAlignment(.center)
            .frame(minHeight: geometry.size.height)
        }
        }
        .safeAreaInset(edge: .bottom) {
            Button { dismiss() } label: {
                Text("확인").font(.headline).foregroundStyle(.black)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .background(.white, in: Capsule())
            }
            .padding(.horizontal, 24).padding(.vertical, 14).background(.black)
        }
        .foregroundStyle(.white)
        .background(Color.black.ignoresSafeArea())
        .preferredColorScheme(.dark)
        .presentationDetents(typeSize > .large ? [.large] : [.height(584), .large])
        .presentationDragIndicator(.visible)
    }
}

private struct SiriLight: View {
    let time: Double

    var body: some View {
        Canvas(opaque: true, colorMode: .linear) { context, size in
            let bounds = CGRect(origin: .zero, size: size)
            context.fill(Path(bounds), with: .color(.black))
            context.translateBy(x: size.width / 2, y: size.height * 0.53)
            let scale = min(size.width / 350, 1.25)
            context.scaleBy(x: scale, y: scale)
            let progress = min(1, max(0, (time - 1.15) / 0.85))
            let open = progress * progress * (3 - 2 * progress)
            let pulse = sin(open * .pi)
            let width = 54 + 84 * open + pulse * 24
            let amplitude = 7 + open * 12 + pulse * 10
            let phase = time * 2.15
            let cool = Color(red: 0.27, green: 0.68, blue: 1)
            let warm = Color(red: 1, green: 0.64, blue: 0.32)
            let halo = CGRect(x: -175, y: -110, width: 350, height: 220)
            context.fill(Path(halo), with: .radialGradient(
                Gradient(colors: [.white.opacity(0.017 + 0.03 * pulse), .white.opacity(0.007), .clear]),
                center: .zero, startRadius: 0, endRadius: 106))
            context.blendMode = .plusLighter
            if open < 1 {
                let r = 55 + 4 * time + 130 * open
                let lens = Path(ellipseIn: CGRect(x: -r, y: -r, width: 2 * r, height: 2 * r))
                context.drawLayer { glass in
                    glass.opacity = 0.8 * (1 - open)
                    let edge = Gradient(colors: [.white, cool, .clear, .white.opacity(0.18), warm, .white,
                                                 cool, .white.opacity(0.12), .clear, warm, .white])
                    let sheen = GraphicsContext.Shading.conicGradient(edge, center: .zero, angle: .radians(0.32 * sin(phase)))
                    glass.stroke(lens, with: sheen, lineWidth: 0.8)
                    glass.clip(to: lens)
                    glass.addFilter(.blur(radius: 4))
                    glass.stroke(lens, with: sheen, lineWidth: 3)
                }
            }

            func strand(_ index: Double) -> Path {
                var path = Path()
                for step in 0...90 {
                    let x = Double(step) / 45 - 1
                    let envelope = (1 - x * x) * (1 - x * x)
                    let y = amplitude * envelope * (sin(phase + x * 3.3 + index) * 0.75 + 0.25 * sin(phase * 1.6 - x * 2))
                    let point = CGPoint(x: x * width, y: y)
                    if step == 0 { path.move(to: point) } else { path.addLine(to: point) }
                }
                return path
            }

            let upper = strand(0)
            let lower = strand(1.65)
            let middle = strand(0.7)
            let start = CGPoint(x: -width, y: 0)
            let end = CGPoint(x: width, y: 0)
            let light = GraphicsContext.Shading.linearGradient(
                Gradient(colors: [.clear, .white.opacity(0.12), .white, .white.opacity(0.15), .clear]),
                startPoint: start, endPoint: end)
            func glow(_ path: Path, _ thickness: Double, _ blur: Double, _ strength: Double) {
                context.drawLayer { layer in
                    layer.opacity = strength
                    layer.addFilter(.blur(radius: blur))
                    layer.stroke(path, with: light, lineWidth: thickness)
                }
            }
            glow(middle, amplitude * 1.5, 18, 0.23 + 0.19 * open)
            glow(upper, amplitude * 0.62, 6, 0.8)
            glow(lower, 5, 5, 0.33)
            for (path, tint) in [(lower, warm), (upper, cool)] {
                context.drawLayer { layer in
                    layer.addFilter(.blur(radius: 1.4))
                    let color = GraphicsContext.Shading.linearGradient(
                        Gradient(colors: [.clear, tint, .white, tint, .clear]), startPoint: start, endPoint: end)
                    layer.stroke(path, with: color, lineWidth: 1.7)
                }
            }
            glow(middle, 3 + 3 * open, 2, 1)
            glow(upper, 2, 0.8, 0.86)
        }
    }
}
