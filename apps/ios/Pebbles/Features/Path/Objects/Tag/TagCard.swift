import SwiftUI

/// The tag's kraft card (#1751, board f2), drawn upright in its own frame
/// and turned by `TagObject`: the card with its shoulders, gradient and the
/// shared fibre and kraft grain; the reinforcing ring and the metal eyelet;
/// the real stone laid on it (`LaidStone`, its own shadow, no ring); the
/// struck date, the title in the app's hand, the people, two lines of the
/// note and the struck emotion. Measures in tag units, `t` points each.
/// Drawn inside the object's raster; no state, no image of its own.
struct TagCard: View {
    let snapshot: MomentObjectSnapshot
    let context: MomentObjectContext
    let title: String
    /// The emotion struck at the foot; nil when the title is already its name.
    let emotion: String?
    let stamp: (date: String, time: String)
    /// Points per tag unit.
    let t: CGFloat
    /// The reader's direction, for the words only: the card's physical parts are drawn left to right.
    let direction: LayoutDirection

    @Environment(\.colorScheme) private var scheme

    /// The board's lift: the contact line, the near shadow and the deep fall, in tag units.
    static let shadows = [
        ObjectShadowLayer(opacity: 1, radius: 0.15, y: 0.34),
        ObjectShadowLayer(opacity: 0.47, radius: 2, y: 2.8),
        ObjectShadowLayer(opacity: 0.5, radius: 4, x: 1.1, y: 7, inset: 2)
    ]

    var body: some View {
        let shape = TagCardShape()
        return ZStack(alignment: .top) {
            shape
                .fill(LinearGradient(colors: [TagPalette.kraftTop, TagPalette.kraftBottom],
                                     startPoint: UnitPoint(x: 0.45, y: 0), endPoint: UnitPoint(x: 0.55, y: 1)))
                .overlay {
                    ZStack {
                        ObjectGrainLayer(kind: .fibre)
                        ObjectGrainLayer(kind: .kraft)
                    }
                    .opacity(0.85)
                }
                .clipShape(shape)
                .colorMultiply(ObjectMaterials.dim(scheme))
                .background {
                    objectCastShadows(shape, fill: TagPalette.kraftBottom, layers: Self.shadows, u: t, scheme: scheme)
                }
            eyelet(t: t)
                .padding(.top, (TagAssembly.eyeletTop - TagAssembly.ring / 2) * t)
            stone(t: t)
                .padding(.top, TagAssembly.stoneTop * t)
            words(t: t)
                .environment(\.layoutDirection, direction)
        }
    }

    /// The reinforcing ring and the metal eyelet through it.
    private func eyelet(t: CGFloat) -> some View {
        let dim = ObjectMaterials.dim(scheme)
        let ring = TagAssembly.ring * t
        let eye = TagAssembly.eyelet * t
        let metal = RadialGradient(stops: [
            .init(color: TagPalette.eyeletHole, location: 0),
            .init(color: TagPalette.eyeletHole, location: 0.425),
            .init(color: TagPalette.eyeletLip, location: 0.45),
            .init(color: TagPalette.eyeletBarrel, location: 0.575),
            .init(color: TagPalette.eyeletRim, location: 0.7),
            .init(color: TagPalette.eyeletFlange, location: 0.925),
            .init(color: TagPalette.eyeletEdge, location: 1)
        ], center: .center, startRadius: 0, endRadius: eye / 2)
        return ZStack {
            Circle()
                .fill(RadialGradient(stops: [
                    .init(color: TagPalette.ringLight, location: 0),
                    .init(color: TagPalette.ringLight, location: 0.6),
                    .init(color: TagPalette.ringDark, location: 1)
                ], center: .center, startRadius: 0, endRadius: ring / 2))
                .overlay {
                    Circle().strokeBorder(LinearGradient(colors: [TagPalette.ringHighlight, .clear],
                                                         startPoint: .top, endPoint: .center),
                                          lineWidth: max(0.3 * t, 0.5))
                }
                .shadow(color: TagPalette.ringShadow, radius: 0.3 * t, y: 0.3 * t)
                .frame(width: ring, height: ring)
            Circle()
                .fill(metal)
                .overlay {
                    // The light catches the flange's upper side.
                    Circle().strokeBorder(AngularGradient(stops: [
                        .init(color: .clear, location: 0),
                        .init(color: TagPalette.eyeletGlint, location: 0.62),
                        .init(color: .clear, location: 0.8),
                        .init(color: .clear, location: 1)
                    ], center: .center), lineWidth: 0.12 * eye)
                    .padding(0.08 * eye)
                }
                .shadow(color: TagPalette.eyeletShadow, radius: 0.3 * t, y: 0.35 * t)
                .frame(width: eye, height: eye)
        }
        .colorMultiply(dim)
    }

    /// The real stone, laid: its width snapped to whole points in pairs, so the
    /// lit stone cache holds one picture per size step, not one per width. A
    /// moment with no pebble lays the blank stone, framed as `neutralMedium`.
    @ViewBuilder
    private func stone(t: CGFloat) -> some View {
        if snapshot.hasPebble {
            LaidStone(valence: snapshot.valence, glyph: snapshot.glyph, palette: context.palette,
                      seed: snapshot.stoneSeed, width: Self.stoneWidth(t: t, valence: snapshot.valence))
        } else {
            let size = PebbleMarkGeometry.frame(width: Self.stoneWidth(t: t, valence: .neutralMedium),
                                                valence: .neutralMedium)
            PebbleStoneView.blank(seed: snapshot.stoneSeed)
                .frame(width: size.width, height: size.height)
                .allowsHitTesting(false)
        }
    }

    /// `TagAssembly.stoneWidth` tag units, narrowed so a tall stone stays
    /// above the words (`TagAssembly.stoneHeight`), rounded down to an even
    /// number of points (at least 2).
    static func stoneWidth(t: CGFloat, valence: Valence) -> CGFloat {
        let aspect = PebbleMarkGeometry.frame(width: 1, valence: valence).width
            / PebbleMarkGeometry.frame(width: 1, valence: valence).height
        let fitted = min(TagAssembly.stoneWidth, TagAssembly.stoneHeight * aspect) * t
        return max(2, (fitted / 2).rounded(.down) * 2)
    }

    // MARK: - The words

    private func words(t: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            dateStamp(t: t)
                .padding(.bottom, 5 * t)
                .layoutPriority(2)
            Text(verbatim: title)
                .spineType(.objectHand(size: TagAssembly.title * t))
                .foregroundStyle(TagPalette.title)
                .lineLimit(3)
                .minimumScaleFactor(0.75)
                .truncationMode(.tail)
                .padding(.bottom, 2.6 * t)
                .layoutPriority(1)
            ObjectPeople(snapshot: snapshot, context: context, namedInFull: TagAssembly.namedInFull,
                         markSide: TagAssembly.mark * t,
                         name: .objectCaps(size: TagAssembly.names * t, trackingEm: TagAssembly.namesTracking),
                         ink: TagPalette.people, lineLimit: 2)
            if let excerpt = snapshot.excerpt {
                Text(verbatim: excerpt)
                    .spineType(.objectPrint(size: TagAssembly.excerpt * t, italic: true))
                    .foregroundStyle(TagPalette.excerpt)
                    .lineLimit(2)
                    .truncationMode(.tail)
                    .padding(.top, 3.4 * t)
                    // Shares the room with the title: a long title shrinks before the note loses its line.
                    .layoutPriority(1)
            }
            Spacer(minLength: 1.5 * t)
            if let emotion {
                struck(Text(verbatim: emotion)
                    .spineType(.objectCaps(size: TagAssembly.emotion * t, trackingEm: TagAssembly.emotionTracking))
                    .foregroundStyle(TagPalette.berry)
                    .lineLimit(1), opacity: 0.8)
                    .frame(maxWidth: .infinity)
                    .layoutPriority(2)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .padding(.top, TagAssembly.textTop * t)
        .padding(.leading, TagAssembly.textLeading * t)
        .padding(.trailing, TagAssembly.textTrailing * t)
        .padding(.bottom, TagAssembly.textBottom * t)
    }

    /// The date struck in a two-cell box, a little askew, the ink worn.
    private func dateStamp(t: CGFloat) -> some View {
        let rule = 0.8 * t
        func cell(_ words: String) -> some View {
            Text(verbatim: words)
                .padding(.vertical, 2.3 * t)
                .padding(.horizontal, 2.8 * t)
        }
        let box = HStack(spacing: 0) {
            cell(stamp.date)
                .overlay(alignment: .trailing) { Rectangle().frame(width: rule) }
            cell(stamp.time)
        }
        .spineType(.objectMono(size: TagAssembly.stamp * t, weight: 700))
        .tracking(0.06 * TagAssembly.stamp * t)
        .lineLimit(1)
        .fixedSize()
        .foregroundStyle(TagPalette.berry)
        .overlay { Rectangle().strokeBorder(TagPalette.berry, lineWidth: rule) }
        return struck(box, opacity: 0.85)
            .rotationEffect(.degrees(TagAssembly.stampTilt))
    }

    /// Ink struck on kraft: worn as the pebble's ink stamp is (the shared
    /// postmark noise under the moment's wear, `cutInkNoise`), multiplied into the card.
    private func struck(_ ink: some View, opacity: Double) -> some View {
        let noise = PostmarkNoiseImage.image(seed: PebbleMarkGeometry.noiseSeed(snapshot.stoneSeed))
        let wear = PebbleMarkGeometry.Wear(snapshot.stoneSeed)
        return ink
            .mask {
                // What the noise leaves of a full layer is the ink that printed.
                Canvas { context, size in
                    let rect = CGRect(origin: .zero, size: size)
                    context.drawLayer { layer in
                        layer.fill(Path(rect), with: .color(Color.pebbles.onSurface))
                        guard let noise else { return }
                        layer.cutInkNoise(noise, in: rect, wear: wear)
                        // A long strike wears finer than a pebble: the same noise again, tiled at the
                        // strike's height, takes the pits a rubber's grain leaves.
                        var fine = layer
                        fine.blendMode = .destinationOut
                        fine.opacity = 0.55
                        let side = 3 * size.height
                        var x: CGFloat = -CGFloat(wear.quadrant) * side / 4
                        while x < size.width {
                            fine.draw(noise, in: CGRect(x: x, y: (size.height - side) / 2, width: side, height: side))
                            x += side
                        }
                    }
                }
            }
            .opacity(opacity)
            .blendMode(.multiply)
    }
}

/// The tag's card: a rectangle with its two top corners cut, from 25 % and
/// 75 % of the width down to 11 % of the height.
struct TagCardShape: Shape {
    func path(in rect: CGRect) -> Path {
        let inset = TagAssembly.shoulderInset * rect.width
        let drop = TagAssembly.shoulderDrop * rect.height
        var path = Path()
        path.move(to: CGPoint(x: rect.minX + inset, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX - inset, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY + drop))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.minY + drop))
        path.closeSubpath()
        return path
    }
}
