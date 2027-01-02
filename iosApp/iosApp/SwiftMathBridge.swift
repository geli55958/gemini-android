import Foundation
import UIKit
import Shared
import SwiftMath

/// Native iOS LaTeX rasterizer bridging `SwiftMath` (`MTMathImage`) into `:shared`'s
/// `IosSwiftMathBridge` without ObjC primitive boxing.
final class SwiftMathBridge: NSObject, IosSwiftMathPngRenderer {

    static let shared = SwiftMathBridge()

    private var cachedScreenScale: CGFloat = 2.0

    static func register() {
        let scale = UIScreen.main.scale
        shared.cachedScreenScale = max(scale, 1.0)
        IosSwiftMathBridge.shared.registerPngRenderer(renderer: shared)
    }

    func renderPng(
        latex: String,
        fontSizePx: Float,
        textColorArgb: Int32,
        displayMode: Bool
    ) -> Data? {
        let trimmed = latex.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        let scale = Thread.isMainThread ? max(UIScreen.main.scale, 1.0) : cachedScreenScale
        // UIGraphicsImageRenderer outputs pixels scaled by `scale`, while `LatexMathRenderer.ios.kt`
        // treats bitmap pixel dimensions 1:1 as logical px; dividing by `scale` keeps Retina output
        // crisp and sized accurately relative to surrounding text.
        let fontSizePt = max(CGFloat(fontSizePx) / scale, 8.0)
        let color = uiColor(fromArgb: textColorArgb)
        let labelMode: MTMathUILabelMode = displayMode ? .display : .text
        let alignment: MTTextAlignment = displayMode ? .center : .left

        let mathImage = MTMathImage(
            latex: trimmed,
            fontSize: fontSizePt,
            textColor: color,
            labelMode: labelMode,
            textAlignment: alignment
        )
        mathImage.contentInsets = MTEdgeInsets(top: 2, left: 2, bottom: 2, right: 2)

        let (error, image) = mathImage.asImage()
        guard error == nil, let renderedImage = image else {
            return nil
        }
        return renderedImage.pngData()
    }

    private func uiColor(fromArgb argb: Int32) -> UIColor {
        let unsigned = UInt32(bitPattern: argb)
        let a = CGFloat((unsigned >> 24) & 0xFF) / 255.0
        let r = CGFloat((unsigned >> 16) & 0xFF) / 255.0
        let g = CGFloat((unsigned >> 8) & 0xFF) / 255.0
        let b = CGFloat(unsigned & 0xFF) / 255.0
        return UIColor(red: r, green: g, blue: b, alpha: a)
    }
}
