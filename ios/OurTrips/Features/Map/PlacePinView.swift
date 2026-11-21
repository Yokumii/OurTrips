import SwiftUI

/// Photo-framed or category-balloon map pin mirroring OurTrips Web's `.map-pin`.
struct PlacePinView: View {
    let place: PlaceDTO
    let coverMedia: MediaDTO?
    let momentCount: Int
    let accentColor: Color
    let isSelected: Bool
    let isDimmed: Bool
    var showLabel: Bool = true

    var body: some View {
        VStack(spacing: 3) {
            ZStack(alignment: .bottomTrailing) {
                if let coverMedia {
                    ZStack(alignment: .topTrailing) {
                        AuthenticatedImageView(path: coverMedia.thumbUrl, mimeTypeHint: coverMedia.mimeType, contentMode: .fill)
                            .frame(width: 40, height: 40)
                            .clipShape(RoundedRectangle(cornerRadius: 8.5, style: .continuous))
                            .padding(2.5)
                            .background(.white, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                            .shadow(color: .black.opacity(isSelected ? 0.32 : 0.22), radius: isSelected ? 10 : 6, y: 3)

                        Circle()
                            .fill(accentColor)
                            .frame(width: 11, height: 11)
                            .overlay(Circle().strokeBorder(.white, lineWidth: 2))
                            .offset(x: 3, y: -3)
                    }
                } else {
                    Image(systemName: BuiltInPlaceKind.sfSymbol(for: place.kind))
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 32, height: 32)
                        .background(accentColor, in: Circle())
                        .overlay(Circle().strokeBorder(.white, lineWidth: 2))
                        .shadow(color: .black.opacity(0.22), radius: 6, y: 3)
                }

                if momentCount > 1 {
                    Text("\(momentCount)")
                        .font(.system(size: 10, weight: .bold, design: .monospaced))
                        .foregroundStyle(OTTheme.background)
                        .padding(.horizontal, 4.5)
                        .frame(minWidth: 18, minHeight: 18)
                        .background(OTTheme.ink, in: Capsule())
                        .overlay(Capsule().strokeBorder(.white, lineWidth: 1.5))
                        .offset(x: 5, y: 4)
                }
            }

            if showLabel {
                Text(place.name)
                    .font(.system(size: 10.5, weight: .medium))
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(OTTheme.background.opacity(0.9), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 5, style: .continuous)
                            .strokeBorder(OTTheme.border.opacity(0.7), lineWidth: 0.5)
                    )
                    .shadow(color: .black.opacity(0.14), radius: 2, y: 1)
                    .frame(maxWidth: 118)
            }
        }
        .scaleEffect(isSelected ? 1.14 : 1.0)
        .opacity(isDimmed ? 0.3 : 1.0)
        .animation(.spring(duration: 0.22), value: isSelected)
        .animation(.easeOut(duration: 0.18), value: isDimmed)
    }
}
