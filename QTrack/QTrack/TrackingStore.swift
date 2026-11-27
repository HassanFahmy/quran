import Foundation

enum TrackerType: String, Codable, CaseIterable {
    case tilawa
    case hifz
    case murajaa
}

enum IncrementUnit: String, Codable, CaseIterable {
    case juz, hizb, rubaa, page, ayah

    var displayName: String {
        switch self {
        case .juz:   return "Juz"
        case .hizb:  return "Hizb"
        case .rubaa: return "Rubʻ"
        case .page:  return "Page"
        case .ayah:  return "Ayah"
        }
    }

    // Total count in the Quran for this unit
    var total: Int {
        switch self {
        case .juz:   return 30
        case .hizb:  return 60
        case .rubaa: return 240
        case .page:  return 604
        case .ayah:  return 6236
        }
    }
}

struct IncrementSetting: Codable {
    var unit: IncrementUnit
    var amount: Int

    var label: String { "\(amount) \(unit.displayName)\(amount > 1 ? "s" : "")" }

    static let defaultTilawa  = IncrementSetting(unit: .hizb,  amount: 1)
    static let defaultHifz    = IncrementSetting(unit: .page,  amount: 1)
    static let defaultMurajaa = IncrementSetting(unit: .rubaa, amount: 1)
}

struct TrackerState: Codable {
    var tilawaValue: Int   // 1-indexed in tilawaIncrement.unit, wraps around
    var hifzValue: Int     // 1-indexed in hifzIncrement.unit, advances only forward
    var murajaaValue: Int  // 1-indexed in murajaaIncrement.unit, wraps within memorized range
    var completionLog: [String: [String]]
    var salatSurah: Int
    var salatVerse: Int
    var tilawaIncrement: IncrementSetting
    var hifzIncrement: IncrementSetting
    var murajaaIncrement: IncrementSetting
}

class TrackingStore: ObservableObject {
    @Published var state: TrackerState

    private let saveKey = "trackerState_v2"

    init() {
        if let data = UserDefaults.standard.data(forKey: saveKey),
           let saved = try? JSONDecoder().decode(TrackerState.self, from: data) {
            self.state = saved
        } else {
            self.state = TrackerState(
                tilawaValue: 1,
                hifzValue: 1,
                murajaaValue: 1,
                completionLog: [:],
                salatSurah: 1,
                salatVerse: 1,
                tilawaIncrement: .defaultTilawa,
                hifzIncrement: .defaultHifz,
                murajaaIncrement: .defaultMurajaa
            )
        }
    }

    // MARK: - Position conversion
    //
    // Rub has two exact coordinates: a start verse and a start page.
    // ayah ↔ rub uses verse-based binary search (exact).
    // page ↔ rub uses page-based binary search (exact).
    // ayah ↔ page uses verseToPage / pageFirstVerse directly.
    // rub ↔ hizb ↔ juz is pure math.
    // All paths through convert() stay in the right coordinate space.

    // Ayah (global 1-6236) → rub: binary search on rub start verses
    private static func ayahToRub(_ gv: Int) -> Int {
        let g = max(1, min(gv, 6236))
        var lo = 0, hi = rubPositions.count - 1
        while lo < hi {
            let mid = (lo + hi + 1) / 2
            if verseToGlobal(rubPositions[mid].surah, rubPositions[mid].ayah) <= g {
                lo = mid
            } else {
                hi = mid - 1
            }
        }
        return lo + 1
    }

    // Page (1-604) → rub: binary search on rub start pages
    private static func pageToRub(_ page: Int) -> Int {
        let p = max(1, min(page, 604))
        var lo = 0, hi = rubPositions.count - 1
        while lo < hi {
            let mid = (lo + hi + 1) / 2
            if rubPositions[mid].page <= p { lo = mid } else { hi = mid - 1 }
        }
        return lo + 1
    }

    // Floor conversion between any two units
    static func convert(_ value: Int, from: IncrementUnit, to: IncrementUnit) -> Int {
        guard from != to else { return value }

        // ayah ↔ page: direct lookup, no rub involved
        if from == .ayah && to == .page {
            let (s, a) = globalToVerse(max(1, min(value, 6236)))
            return verseToPage[s * 1000 + a] ?? 1
        }
        if from == .page && to == .ayah {
            let v = pageFirstVerse[max(1, min(value, 604)) - 1]
            return verseToGlobal(v.surah, v.ayah)
        }

        // Everything else pivots through rub —
        // but uses verse- or page-based search depending on source
        let rub: Int
        switch from {
        case .ayah:  rub = ayahToRub(value)
        case .page:  rub = pageToRub(value)
        case .rubaa: rub = max(1, min(value, 240))
        case .hizb:  rub = (max(1, min(value, 60))  - 1) * 4 + 1
        case .juz:   rub = (max(1, min(value, 30))  - 1) * 8 + 1
        }

        let r = max(1, min(rub, 240))
        switch to {
        case .ayah:  return verseToGlobal(rubPositions[r - 1].surah, rubPositions[r - 1].ayah)
        case .page:  return rubPositions[r - 1].page
        case .rubaa: return r
        case .hizb:  return (r - 1) / 4 + 1
        case .juz:   return (r - 1) / 8 + 1
        }
    }

    // MARK: - Verse / global-index helpers

    static func verseToGlobal(_ surah: Int, _ ayah: Int) -> Int {
        surahs.prefix(surah - 1).reduce(0) { $0 + $1.verses } + ayah
    }

    static func globalToVerse(_ n: Int) -> (surah: Int, ayah: Int) {
        var rem = max(1, n)
        for s in surahs {
            if rem <= s.verses { return (s.number, rem) }
            rem -= s.verses
        }
        return (114, 6)
    }

    // MARK: - Position display labels

    static func positionLabel(_ value: Int, unit: IncrementUnit) -> String {
        switch unit {
        case .juz:
            return "Juz \(value)"
        case .hizb:
            let juz  = (value - 1) / 2 + 1
            let half = (value - 1) % 2 == 0 ? "1st" : "2nd"
            return "Hizb \(value), Juz \(juz), \(half) half"
        case .rubaa:
            let hizb      = (value - 1) / 4 + 1
            let rubInHizb = (value - 1) % 4 + 1
            return "Hizb \(hizb), Rubʻ \(rubInHizb)"
        case .page:
            return "Page \(value)"
        case .ayah:
            let (surah, ayah) = globalToVerse(value)
            return "Surah \(surah), Verse \(ayah)"
        }
    }

    // MARK: - Murajaa range (how far the memorized portion extends in murajaa's unit)

    var murajaaMax: Int {
        max(1, Self.convert(state.hifzValue, from: state.hifzIncrement.unit, to: state.murajaaIncrement.unit))
    }

    // MARK: - Persistence

    private var todayString: String {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: Date())
    }

    private func save() {
        if let data = try? JSONEncoder().encode(state) {
            UserDefaults.standard.set(data, forKey: saveKey)
        }
    }

    private func logCompletion(_ type: TrackerType) {
        let today = todayString
        var entries = state.completionLog[today] ?? []
        entries.append(type.rawValue)
        state.completionLog[today] = entries
    }

    func completions(for date: Date) -> Set<TrackerType> {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        let key = f.string(from: date)
        guard let entries = state.completionLog[key] else { return [] }
        return Set(entries.compactMap { TrackerType(rawValue: $0) })
    }

    private func removeCompletion(_ type: TrackerType) {
        let today = todayString
        var entries = state.completionLog[today] ?? []
        if let idx = entries.firstIndex(of: type.rawValue) { entries.remove(at: idx) }
        state.completionLog[today] = entries
    }

    // MARK: - Tilawa (wraps around the full Quran)

    func completeTilawa() {
        logCompletion(.tilawa)
        let n = state.tilawaIncrement.unit.total
        state.tilawaValue = ((state.tilawaValue - 1 + state.tilawaIncrement.amount) % n) + 1
        save()
    }

    func undoTilawa() {
        guard completions(for: Date()).contains(.tilawa) else { return }
        removeCompletion(.tilawa)
        let n = state.tilawaIncrement.unit.total
        let a = state.tilawaIncrement.amount % n
        state.tilawaValue = ((state.tilawaValue - 1 - a + n) % n) + 1
        save()
    }

    // MARK: - Hifz (advances forward only, up to unit total)

    func completeHifz() {
        logCompletion(.hifz)
        state.hifzValue = min(state.hifzValue + state.hifzIncrement.amount, state.hifzIncrement.unit.total)
        clampMurajaa()
        save()
    }

    func undoHifz() {
        guard completions(for: Date()).contains(.hifz) else { return }
        removeCompletion(.hifz)
        state.hifzValue = max(state.hifzValue - state.hifzIncrement.amount, 1)
        clampMurajaa()
        save()
    }

    // MARK: - Muraja'a (wraps within memorized range)

    func completeMurajaa() {
        let m = murajaaMax
        logCompletion(.murajaa)
        state.murajaaValue = ((state.murajaaValue - 1 + state.murajaaIncrement.amount) % m) + 1
        save()
    }

    func undoMurajaa() {
        guard completions(for: Date()).contains(.murajaa) else { return }
        removeCompletion(.murajaa)
        let m = murajaaMax
        let a = state.murajaaIncrement.amount % m
        state.murajaaValue = ((state.murajaaValue - 1 - a + m) % m) + 1
        save()
    }

    // MARK: - Manual position setters

    func setTilawaValue(_ value: Int) {
        state.tilawaValue = max(1, min(value, state.tilawaIncrement.unit.total))
        save()
    }

    func setHifzValue(_ value: Int) {
        state.hifzValue = max(1, min(value, state.hifzIncrement.unit.total))
        clampMurajaa()
        save()
    }

    func setMurajaaValue(_ value: Int) {
        state.murajaaValue = max(1, min(value, murajaaMax))
        save()
    }

    private func clampMurajaa() {
        state.murajaaValue = max(1, min(state.murajaaValue, murajaaMax))
    }

    // MARK: - Increment setters (floor-convert position to new unit on change)

    func setTilawaIncrement(_ setting: IncrementSetting) {
        if setting.unit != state.tilawaIncrement.unit {
            state.tilawaValue = Self.convert(state.tilawaValue, from: state.tilawaIncrement.unit, to: setting.unit)
        }
        state.tilawaIncrement = setting
        save()
    }

    func setHifzIncrement(_ setting: IncrementSetting) {
        if setting.unit != state.hifzIncrement.unit {
            state.hifzValue = Self.convert(state.hifzValue, from: state.hifzIncrement.unit, to: setting.unit)
        }
        state.hifzIncrement = setting
        clampMurajaa()
        save()
    }

    func setMurajaaIncrement(_ setting: IncrementSetting) {
        if setting.unit != state.murajaaIncrement.unit {
            state.murajaaValue = Self.convert(state.murajaaValue, from: state.murajaaIncrement.unit, to: setting.unit)
        }
        state.murajaaIncrement = setting
        clampMurajaa()
        save()
    }

    // MARK: - Salat

    func setSalatPosition(surah: Int, verse: Int) {
        state.salatSurah = max(1, min(surah, 114))
        let maxVerses = surahs[state.salatSurah - 1].verses
        state.salatVerse = max(1, min(verse, maxVerses))
        save()
    }
}
