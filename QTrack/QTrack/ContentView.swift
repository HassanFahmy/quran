import SwiftUI

struct ContentView: View {
    var body: some View {
        TabView {
            TodayView()
                .tabItem {
                    Label("Today", systemImage: "checkmark.circle")
                }
            CalendarView()
                .tabItem {
                    Label("Calendar", systemImage: "calendar")
                }
            SettingsView()
                .tabItem {
                    Label("Settings", systemImage: "slider.horizontal.3")
                }
        }
    }
}

// MARK: - Today Tab

struct TodayView: View {
    @EnvironmentObject var store: TrackingStore

    private var todayCompletions: Set<TrackerType> {
        store.completions(for: Date())
    }

    private var salatSurahBinding: Binding<Int> {
        Binding(
            get: { store.state.salatSurah },
            set: { store.setSalatPosition(surah: $0, verse: 1) }
        )
    }

    private var salatVerseBinding: Binding<Int> {
        Binding(
            get: { store.state.salatVerse },
            set: { store.setSalatPosition(surah: store.state.salatSurah, verse: $0) }
        )
    }

    var body: some View {
        NavigationView {
            List {
                Section {
                    TrackerRow(
                        title: "Read \(TrackingStore.positionLabel(store.state.tilawaValue, unit: store.state.tilawaIncrement.unit))",
                        subtitle: store.state.tilawaIncrement.label,
                        doneToday: todayCompletions.contains(.tilawa),
                        tint: .blue,
                        action: store.completeTilawa,
                        undoAction: store.undoTilawa
                    )
                } header: {
                    Text("Tilawa (Reading)")
                }

                Section {
                    TrackerRow(
                        title: "Memorize \(TrackingStore.positionLabel(store.state.hifzValue, unit: store.state.hifzIncrement.unit))",
                        subtitle: store.state.hifzIncrement.label,
                        doneToday: todayCompletions.contains(.hifz),
                        tint: .green,
                        action: store.completeHifz,
                        undoAction: store.undoHifz
                    )
                } header: {
                    Text("Hifz (Memorization)")
                }

                Section {
                    TrackerRow(
                        title: "Review \(TrackingStore.positionLabel(store.state.murajaaValue, unit: store.state.murajaaIncrement.unit))",
                        subtitle: "\(store.state.murajaaIncrement.label) · cycling over memorized portion",
                        doneToday: todayCompletions.contains(.murajaa),
                        tint: .orange,
                        action: store.completeMurajaa,
                        undoAction: store.undoMurajaa
                    )
                } header: {
                    Text("Muraja'a (Review)")
                }

                Section {
                    let surah = surahs[store.state.salatSurah - 1]
                    HStack {
                        Text("\(surah.english)")
                            .font(.headline)
                        Text(surah.arabic)
                            .font(.headline)
                            .foregroundStyle(.secondary)
                        Spacer()
                        Text("Verse \(store.state.salatVerse)")
                            .foregroundStyle(.secondary)
                    }
                    HStack(spacing: 0) {
                        Picker("Surah", selection: salatSurahBinding) {
                            ForEach(1...114, id: \.self) { n in
                                Text("\(n). \(surahs[n - 1].english)").tag(n)
                            }
                        }
                        .pickerStyle(.wheel)
                        .frame(maxWidth: .infinity)

                        Picker("Verse", selection: salatVerseBinding) {
                            ForEach(1...surahs[store.state.salatSurah - 1].verses, id: \.self) { v in
                                Text("\(v)").tag(v)
                            }
                        }
                        .pickerStyle(.wheel)
                        .frame(width: 180)
                    }
                    .frame(height: 150)
                } header: {
                    Text("Salat (Prayer)")
                } footer: {
                    Text("Your current recitation position — not logged to calendar")
                }

                Section("Progress") {
                    ProgressRow(
                        label: "Tilawa cycle",
                        value: store.state.tilawaValue - 1,
                        total: store.state.tilawaIncrement.unit.total
                    )
                    ProgressRow(
                        label: "Hifz progress",
                        value: store.state.hifzValue - 1,
                        total: store.state.hifzIncrement.unit.total
                    )
                }
            }
            .navigationTitle("Quran Tracking")
            .navigationBarTitleDisplayMode(.inline)
        }
    }


}

struct TrackerRow: View {
    let title: String
    let subtitle: String
    let doneToday: Bool
    let tint: Color
    let action: () -> Void
    let undoAction: () -> Void

    @State private var justCompleted = false

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.body)
                Text(subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            Image(systemName: justCompleted ? "checkmark.circle.fill" : (doneToday ? "checkmark.circle.fill" : "circle"))
                .font(.title2)
                .foregroundStyle(justCompleted ? .green : (doneToday ? tint : .gray))
                .padding(8)
                .contentShape(Rectangle())
                .onTapGesture {
                    if doneToday && !justCompleted {
                        undoAction()
                    } else {
                        iterate()
                    }
                }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            iterate()
        }
        .listRowBackground(doneToday ? tint.opacity(0.1) : Color.clear)
    }

    private func iterate() {
        withAnimation(.easeInOut(duration: 0.3)) {
            justCompleted = true
        }
        action()
        DispatchQueue.main.asyncAfter(deadline: .now() + 1) {
            withAnimation { justCompleted = false }
        }
    }
}

struct ProgressRow: View {
    let label: String
    let value: Int
    let total: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(label)
                Spacer()
                Text("\(value)/\(total)")
                    .foregroundStyle(.secondary)
            }
            ProgressView(value: Double(value), total: Double(total))
        }
    }
}

#Preview {
    ContentView()
        .environmentObject(TrackingStore())
}
