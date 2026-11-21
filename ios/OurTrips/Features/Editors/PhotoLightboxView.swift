import SwiftUI
import UIKit

/// Full-screen swipeable, pinch-to-zoom, and pannable photo lightbox with Liquid Glass controls.
/// Uses native `UIScrollView` per raster photo so panning zoomed regions and swiping between pages
/// cooperate seamlessly without gesture conflicts.
struct PhotoLightboxView: View {
    private struct SharePhotoPayload: Identifiable {
        let id = UUID()
        let image: UIImage
    }

    @Environment(\.dismiss) private var dismiss

    let media: [MediaDTO]
    let initialIndex: Int

    @State private var currentIndex = 0
    @State private var resetRevision = 0
    @State private var dismissDragY: CGFloat = 0
    @State private var sharePayload: SharePhotoPayload? = nil
    @State private var isPreparingShare = false

    private var backdropOpacity: Double {
        max(0.25, 1.0 - Double(abs(dismissDragY)) / 320.0)
    }

    var body: some View {
        ZStack {
            Color.black
                .opacity(backdropOpacity)
                .ignoresSafeArea()

            TabView(selection: $currentIndex) {
                ForEach(Array(media.enumerated()), id: \.element.id) { idx, item in
                    LightboxMediaPage(
                        item: item,
                        resetToken: idx == currentIndex ? 0 : resetRevision
                    )
                    .tag(idx)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .offset(y: dismissDragY)
            .simultaneousGesture(
                DragGesture(minimumDistance: 24)
                    .onChanged { value in
                        // Only track clearly vertical downward drags so horizontal page swipes stay fluid
                        let isVertical = abs(value.translation.height) > abs(value.translation.width) * 1.4
                        if isVertical && value.translation.height > 0 {
                            dismissDragY = value.translation.height
                        }
                    }
                    .onEnded { value in
                        if dismissDragY > 110 || value.predictedEndTranslation.height > 260 {
                            dismiss()
                        } else {
                            withAnimation(.spring(duration: 0.25)) {
                                dismissDragY = 0
                            }
                        }
                    }
            )
            .onChange(of: currentIndex) { _, _ in
                resetRevision += 1
            }

            // Floating Liquid Glass Top Chrome
            VStack {
                HStack(spacing: 10) {
                    if media.count > 1 {
                        Text("\(currentIndex + 1) / \(media.count)")
                            .font(.caption.monospaced().weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .glassEffect(.regular, in: .capsule)
                            .accessibilityIdentifier("lightbox.counter")
                    }

                    Spacer()

                    Button {
                        Task { await shareCurrentPhoto() }
                    } label: {
                        Group {
                            if isPreparingShare {
                                ProgressView()
                                    .controlSize(.small)
                                    .tint(.white)
                            } else {
                                Image(systemName: "square.and.arrow.up")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.white)
                            }
                        }
                        .frame(width: 38, height: 38)
                        .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                    .disabled(isPreparingShare || !media.indices.contains(currentIndex))
                    .accessibilityLabel("分享或保存照片")

                    Button {
                        dismiss()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white)
                            .frame(width: 38, height: 38)
                            .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("关闭相册")
                    .accessibilityIdentifier("lightbox.closeButton")
                }
                .padding(.horizontal, 18)
                .padding(.top, 12)
                .opacity(dismissDragY > 10 ? 0.35 : 1)

                Spacer()
            }
        }
        .sheet(item: $sharePayload) { payload in
            LightboxShareSheet(items: [payload.image])
                .ignoresSafeArea()
        }
        .onAppear {
            currentIndex = initialIndex
        }
        .environment(\.colorScheme, .dark)
        .preferredColorScheme(.dark)
    }

    private func shareCurrentPhoto() async {
        guard media.indices.contains(currentIndex) else { return }
        isPreparingShare = true
        defer { isPreparingShare = false }
        let item = media[currentIndex]
        if case .image(let img) = await AuthenticatedImageLoader.shared.load(path: item.url, mimeTypeHint: item.mimeType) {
            sharePayload = SharePhotoPayload(image: img)
        }
    }
}

private struct LightboxShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

private struct LightboxMediaPage: View {
    let item: MediaDTO
    let resetToken: Int

    @State private var loaded: LoadedMedia?
    @State private var failed = false

    // Fallback zoom/pan state for demo SVG cards
    @State private var svgScale: CGFloat = 1.0
    @State private var svgLastScale: CGFloat = 1.0
    @State private var svgOffset: CGSize = .zero
    @State private var svgLastOffset: CGSize = .zero

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()

            switch loaded {
            case .image(let uiImage):
                ZoomableImageScrollView(image: uiImage, resetToken: resetToken)
                    .ignoresSafeArea()
            case .svg:
                GeometryReader { geo in
                    AuthenticatedImageView(path: item.url, mimeTypeHint: item.mimeType, contentMode: .fit)
                        .frame(width: geo.size.width, height: geo.size.height)
                        .scaleEffect(svgScale)
                        .offset(svgOffset)
                        .gesture(
                            MagnifyGesture()
                                .onChanged { value in
                                    svgScale = max(1.0, min(4.0, svgLastScale * value.magnification))
                                    svgOffset = clampedOffset(svgOffset, in: geo.size, scale: svgScale)
                                }
                                .onEnded { _ in
                                    svgLastScale = svgScale
                                    if svgScale <= 1.01 {
                                        withAnimation(.spring(duration: 0.25)) {
                                            svgScale = 1.0
                                            svgLastScale = 1.0
                                            svgOffset = .zero
                                            svgLastOffset = .zero
                                        }
                                    } else {
                                        svgLastOffset = svgOffset
                                    }
                                }
                        )
                        .simultaneousGesture(
                            DragGesture(minimumDistance: 6)
                                .onChanged { value in
                                    guard svgScale > 1.01 else { return }
                                    let proposed = CGSize(
                                        width: svgLastOffset.width + value.translation.width,
                                        height: svgLastOffset.height + value.translation.height
                                    )
                                    svgOffset = clampedOffset(proposed, in: geo.size, scale: svgScale)
                                }
                                .onEnded { _ in
                                    guard svgScale > 1.01 else { return }
                                    svgLastOffset = svgOffset
                                },
                            isEnabled: svgScale > 1.01
                        )
                        .onTapGesture(count: 2) {
                            withAnimation(.spring(duration: 0.25)) {
                                if svgScale > 1.2 {
                                    svgScale = 1.0
                                    svgLastScale = 1.0
                                    svgOffset = .zero
                                    svgLastOffset = .zero
                                } else {
                                    svgScale = 2.4
                                    svgLastScale = 2.4
                                }
                            }
                        }
                }
                .onChange(of: resetToken) { _, _ in
                    svgScale = 1.0
                    svgLastScale = 1.0
                    svgOffset = .zero
                    svgLastOffset = .zero
                }
            case nil:
                if failed {
                    VStack(spacing: 8) {
                        Image(systemName: "photo")
                            .font(.largeTitle)
                            .foregroundStyle(.white.opacity(0.6))
                        Text("图片加载失败")
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.6))
                    }
                } else {
                    ProgressView()
                        .tint(.white)
                }
            }
        }
        .task(id: item.url) {
            failed = false
            let result = await AuthenticatedImageLoader.shared.load(path: item.url, mimeTypeHint: item.mimeType)
            loaded = result
            if result == nil {
                failed = true
            }
        }
    }

    private func clampedOffset(_ proposed: CGSize, in size: CGSize, scale: CGFloat) -> CGSize {
        let maxX = max(0, (size.width * (scale - 1)) / 2)
        let maxY = max(0, (size.height * (scale - 1)) / 2)
        return CGSize(
            width: max(-maxX, min(maxX, proposed.width)),
            height: max(-maxY, min(maxY, proposed.height))
        )
    }
}

/// Native `UIScrollView` zoom & pan container matching iOS Photos behavior:
/// - At 1.0x zoom, horizontal swipes pass cleanly to the parent `TabView(.page)`.
/// - When zoomed (> 1.0x), panning moves smoothly within image bounds and double-tap zooms around the tap point.
private struct ZoomableImageScrollView: UIViewRepresentable {
    let image: UIImage
    let resetToken: Int

    func makeCoordinator() -> Coordinator {
        Coordinator()
    }

    func makeUIView(context: Context) -> CenteredZoomScrollView {
        let scrollView = CenteredZoomScrollView()
        scrollView.delegate = context.coordinator
        scrollView.minimumZoomScale = 1.0
        scrollView.maximumZoomScale = 4.0
        scrollView.bouncesZoom = true
        scrollView.showsHorizontalScrollIndicator = false
        scrollView.showsVerticalScrollIndicator = false
        scrollView.backgroundColor = .clear
        scrollView.contentInsetAdjustmentBehavior = .never

        let imageView = UIImageView(image: image)
        imageView.contentMode = .scaleAspectFit
        imageView.isUserInteractionEnabled = true
        scrollView.setImageView(imageView)

        context.coordinator.scrollView = scrollView
        context.coordinator.imageView = imageView
        context.coordinator.lastResetToken = resetToken

        let doubleTap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handleDoubleTap(_:)))
        doubleTap.numberOfTapsRequired = 2
        scrollView.addGestureRecognizer(doubleTap)

        return scrollView
    }

    func updateUIView(_ scrollView: CenteredZoomScrollView, context: Context) {
        if context.coordinator.imageView?.image !== image {
            context.coordinator.imageView?.image = image
            scrollView.resetLayout()
        }
        if context.coordinator.lastResetToken != resetToken {
            context.coordinator.lastResetToken = resetToken
            if scrollView.zoomScale != 1.0 {
                scrollView.setZoomScale(1.0, animated: false)
                scrollView.centerImageView()
            }
        }
    }

    final class Coordinator: NSObject, UIScrollViewDelegate {
        weak var scrollView: CenteredZoomScrollView?
        weak var imageView: UIImageView?
        var lastResetToken: Int = 0

        func viewForZooming(in scrollView: UIScrollView) -> UIView? {
            imageView
        }

        func scrollViewDidZoom(_ scrollView: UIScrollView) {
            (scrollView as? CenteredZoomScrollView)?.centerImageView()
        }

        @objc func handleDoubleTap(_ gesture: UITapGestureRecognizer) {
            guard let scrollView, let imageView else { return }
            if scrollView.zoomScale > 1.05 {
                scrollView.setZoomScale(1.0, animated: true)
            } else {
                let targetScale: CGFloat = 2.5
                let tapPoint = gesture.location(in: imageView)
                let w = scrollView.bounds.width / targetScale
                let h = scrollView.bounds.height / targetScale
                let zoomRect = CGRect(x: tapPoint.x - w / 2, y: tapPoint.y - h / 2, width: w, height: h)
                scrollView.zoom(to: zoomRect, animated: true)
            }
        }
    }
}

private final class CenteredZoomScrollView: UIScrollView {
    private var hostedImageView: UIImageView?
    private var lastBoundsSize: CGSize = .zero

    func setImageView(_ view: UIImageView) {
        hostedImageView?.removeFromSuperview()
        hostedImageView = view
        addSubview(view)
        resetLayout()
    }

    func resetLayout() {
        lastBoundsSize = .zero
        setNeedsLayout()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        guard let imageView = hostedImageView, bounds.size.width > 0, bounds.size.height > 0 else { return }
        if lastBoundsSize != bounds.size {
            lastBoundsSize = bounds.size
            zoomScale = 1.0
            let fitted = fittedImageSize(for: imageView.image, in: bounds.size)
            imageView.frame = CGRect(origin: .zero, size: fitted)
            contentSize = fitted
            centerImageView()
        }
    }

    private func fittedImageSize(for image: UIImage?, in container: CGSize) -> CGSize {
        guard let image, image.size.width > 0, image.size.height > 0 else {
            return container
        }
        let widthRatio = container.width / image.size.width
        let heightRatio = container.height / image.size.height
        let scale = min(widthRatio, heightRatio)
        return CGSize(width: image.size.width * scale, height: image.size.height * scale)
    }

    func centerImageView() {
        guard let imageView = hostedImageView else { return }
        let offsetX = max((bounds.width - contentSize.width) * 0.5, 0)
        let offsetY = max((bounds.height - contentSize.height) * 0.5, 0)
        imageView.center = CGPoint(
            x: contentSize.width * 0.5 + offsetX,
            y: contentSize.height * 0.5 + offsetY
        )
    }
}
