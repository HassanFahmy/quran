import SwiftUI

struct SettingsView: View {
    @EnvironmentObject var store: TrackingStore
    @FocusState private var focusedField: Field?

    @State private var tilawaText: String = ""
    @State private var hifzText: String = ""
    @State private var murajaaText: String = ""

    private enum Field {
        case tilawa, hifz, murajaa
    }

    @ViewBuilder
    private func incrementControls(
        setting: IncrementSetting,
        onUnitChange: @escaping (IncrementUnit) -> Void,
        onAmountChange: @escaping (Int) -> Void
    ) -> some View {
        Picker("Unit", selection: Binding(get: { setting.unit }, set: onUnitChange)) {
            ForEach(IncrementUnit.allCases, id: \.self) { u in
                Text(u.displayName).tag(u)
            }
        }
        Stepper(
            "Amount: \(setting.amount)",
            value: Binding(get: { setting.amount }, set: onAmountChange),
            in: 1...30
        )
    }

    var body: some View {
        NavigationView {
            List {
                // Tilawa
                let tu = store.state.tilawaIncrement.unit
                Section {
                    Text("Current: \(TrackingStore.positionLabel(store.state.tilawaValue, unit: tu)) of \(tu.total)")
                    HStack {
                        TextField("\(tu.displayName) (1–\(tu.total))", text: $tilawaText)
                            .keyboardType(.numberPad)
                            .focused($focusedField, equals: .tilawa)
                        Button("Set") {
                            if let val = Int(tilawaText) { store.setTilawaValue(val) }
                            tilawaText = ""
                            focusedField = nil
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    incrementControls(
                        setting: store.state.tilawaIncrement,
                        onUnitChange: { store.setTilawaIncrement(IncrementSetting(unit: $0, amount: store.state.tilawaIncrement.amount)) },
                        onAmountChange: { store.setTilawaIncrement(IncrementSetting(unit: store.state.tilawaIncrement.unit, amount: $0)) }
                    )
                } header: {
                    Text("Tilawa (Reading)")
                } footer: {
                    Text("Increment per session")
                }

                // Hifz
                let hu = store.state.hifzIncrement.unit
                Section {
                    Text("Current: \(TrackingStore.positionLabel(store.state.hifzValue, unit: hu)) of \(hu.total)")
                    HStack {
                        TextField("\(hu.displayName) (1–\(hu.total))", text: $hifzText)
                            .keyboardType(.numberPad)
                            .focused($focusedField, equals: .hifz)
                        Button("Set") {
                            if let val = Int(hifzText) { store.setHifzValue(val) }
                            hifzText = ""
                            focusedField = nil
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    incrementControls(
                        setting: store.state.hifzIncrement,
                        onUnitChange: { store.setHifzIncrement(IncrementSetting(unit: $0, amount: store.state.hifzIncrement.amount)) },
                        onAmountChange: { store.setHifzIncrement(IncrementSetting(unit: store.state.hifzIncrement.unit, amount: $0)) }
                    )
                } header: {
                    Text("Hifz (Memorization)")
                } footer: {
                    let memorizedInMurajaaUnit = store.murajaaMax
                    Text("Increment per session · \(memorizedInMurajaaUnit) \(store.state.murajaaIncrement.unit.displayName) memorized")
                }

                // Muraja'a
                let mu = store.state.murajaaIncrement.unit
                Section {
                    Text("Current: \(TrackingStore.positionLabel(store.state.murajaaValue, unit: mu)) of \(store.murajaaMax)")
                    HStack {
                        TextField("\(mu.displayName) (1–\(store.murajaaMax))", text: $murajaaText)
                            .keyboardType(.numberPad)
                            .focused($focusedField, equals: .murajaa)
                        Button("Set") {
                            if let val = Int(murajaaText) { store.setMurajaaValue(val) }
                            murajaaText = ""
                            focusedField = nil
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    incrementControls(
                        setting: store.state.murajaaIncrement,
                        onUnitChange: { store.setMurajaaIncrement(IncrementSetting(unit: $0, amount: store.state.murajaaIncrement.amount)) },
                        onAmountChange: { store.setMurajaaIncrement(IncrementSetting(unit: store.state.murajaaIncrement.unit, amount: $0)) }
                    )
                } header: {
                    Text("Muraja'a (Review)")
                } footer: {
                    Text("Cycles through memorized portion")
                }
            }
            .navigationTitle("Settings")
            .onTapGesture {
                focusedField = nil
            }
        }
    }
}

#Preview {
    SettingsView()
        .environmentObject(TrackingStore())
}
