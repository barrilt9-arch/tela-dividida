// Tela Dividida: dois navegadores na mesma tela (iOS 16 ou superior)

import Combine
import SwiftUI
import WebKit

@main
struct TelaDivididaApp: App {
    var body: some Scene {
        WindowGroup { TelaPrincipal() }
    }
}

// MARK: - Navegador

final class Navegador: NSObject, ObservableObject, WKNavigationDelegate, WKUIDelegate {
    let webView: WKWebView

    @Published var endereco = ""
    @Published var carregando = false
    @Published var podeVoltar = false
    @Published var podeAvancar = false
    @Published var erro: String?
    @Published private(set) var modoComputador: Bool

    private let chave: String
    private var chaveModo: String { chave + "_computador" }
    private static let agenteComputador = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Safari/605.1.15"
    private var observadores = Set<AnyCancellable>()

    init(chave: String, inicial: String) {
        self.chave = chave
        modoComputador = UserDefaults.standard.bool(forKey: chave + "_computador")
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true // vídeo toca sem abrir em tela cheia
        config.applicationNameForUserAgent = "Version/18.5 Mobile/15E148 Safari/604.1"
        webView = WKWebView(frame: .zero, configuration: config)
        super.init()

        webView.navigationDelegate = self
        webView.uiDelegate = self
        webView.allowsBackForwardNavigationGestures = true
        webView.customUserAgent = modoComputador ? Self.agenteComputador : nil

        webView.publisher(for: \.url)
            .compactMap { $0?.absoluteString }
            .receive(on: DispatchQueue.main)
            .sink { [weak self] url in
                guard let self else { return }
                self.endereco = url
                UserDefaults.standard.set(url, forKey: self.chave)
            }
            .store(in: &observadores)
        webView.publisher(for: \.isLoading)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.carregando = $0 }
            .store(in: &observadores)
        webView.publisher(for: \.canGoBack)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.podeVoltar = $0 }
            .store(in: &observadores)
        webView.publisher(for: \.canGoForward)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.podeAvancar = $0 }
            .store(in: &observadores)

        // Reabre o último site usado nesta metade da tela
        abrir(UserDefaults.standard.string(forKey: chave) ?? inicial)
    }

    /// Aceita um link completo, um domínio ("youtube.com") ou um texto para pesquisar.
    func abrir(_ entrada: String) {
        let texto = entrada.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !texto.isEmpty else { return }

        let minusculo = texto.lowercased()
        var destino: URL?
        if minusculo.hasPrefix("http://") || minusculo.hasPrefix("https://") {
            destino = URL(string: texto)
        } else if texto.contains("."), !texto.contains(where: \.isWhitespace) {
            destino = URL(string: "https://" + texto)
        }
        if destino == nil {
            var busca = URLComponents(string: "https://www.google.com/search")
            busca?.queryItems = [URLQueryItem(name: "q", value: texto)]
            destino = busca?.url
        }
        guard let url = destino else { return }
        erro = nil
        endereco = url.absoluteString
        webView.load(URLRequest(url: url))
    }

    func recarregarOuParar() {
        if carregando {
            webView.stopLoading()
        } else if webView.url == nil || erro != nil {
            abrir(endereco)
        } else {
            webView.reload()
        }
    }

    /// Alguns sites, como o WhatsApp Web, só funcionam na versão para computador.
    func alternarModoComputador() {
        modoComputador.toggle()
        UserDefaults.standard.set(modoComputador, forKey: chaveModo)
        webView.customUserAgent = modoComputador ? Self.agenteComputador : nil
        abrir(endereco)
    }

    func webView(_ webView: WKWebView,
                 decidePolicyFor navigationAction: WKNavigationAction,
                 preferences: WKWebpagePreferences,
                 decisionHandler: @escaping (WKNavigationActionPolicy, WKWebpagePreferences) -> Void) {
        preferences.preferredContentMode = modoComputador ? .desktop : .mobile
        // Telefone, e-mail e SMS abrem no app do iPhone
        if let url = navigationAction.request.url,
           ["tel", "mailto", "sms", "facetime"].contains(url.scheme?.lowercased() ?? "") {
            if navigationAction.navigationType == .linkActivated { UIApplication.shared.open(url) }
            decisionHandler(.cancel, preferences)
            return
        }
        decisionHandler(.allow, preferences)
    }

    // Avisos e confirmações dos sites
    private func mostrarAviso(_ frame: WKFrameInfo, _ mensagem: String, botoes: [UIAlertAction], seFalhar: () -> Void) {
        var tela = webView.window?.rootViewController
        while let acima = tela?.presentedViewController { tela = acima }
        guard let tela, !(tela is UIAlertController) else { return seFalhar() }
        let aviso = UIAlertController(title: frame.securityOrigin.host, message: mensagem, preferredStyle: .alert)
        botoes.forEach(aviso.addAction)
        tela.present(aviso, animated: true)
    }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        mostrarAviso(frame, message, botoes: [
            UIAlertAction(title: "OK", style: .default) { _ in completionHandler() },
        ], seFalhar: completionHandler)
    }

    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        mostrarAviso(frame, message, botoes: [
            UIAlertAction(title: "Cancelar", style: .cancel) { _ in completionHandler(false) },
            UIAlertAction(title: "OK", style: .default) { _ in completionHandler(true) },
        ], seFalhar: { completionHandler(false) })
    }

    // Se o iOS encerrar a página por falta de memória, recarrega
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        webView.reload()
    }

    // Links que abririam uma nova aba abrem na mesma metade da tela
    func webView(_ webView: WKWebView,
                 createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction,
                 windowFeatures: WKWindowFeatures) -> WKWebView? {
        if navigationAction.targetFrame == nil {
            webView.load(navigationAction.request)
        }
        return nil
    }

    func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
        erro = nil
    }

    func webView(_ webView: WKWebView,
                 didFailProvisionalNavigation navigation: WKNavigation!,
                 withError error: Error) {
        let falha = error as NSError
        // Ignora carregamento cancelado ou interrompido por outro
        if falha.domain == NSURLErrorDomain, falha.code != NSURLErrorCancelled {
            erro = falha.localizedDescription
        }
    }
}

struct VisaoWeb: UIViewRepresentable {
    let webView: WKWebView
    func makeUIView(context: Context) -> WKWebView { webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

// MARK: - Uma metade da tela

struct Painel: View {
    @ObservedObject var navegador: Navegador
    @State private var texto = ""
    @FocusState private var editando: Bool

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                Button { navegador.webView.goBack() } label: {
                    Image(systemName: "chevron.left")
                }
                .disabled(!navegador.podeVoltar)
                .accessibilityLabel("Voltar")

                Button { navegador.webView.goForward() } label: {
                    Image(systemName: "chevron.right")
                }
                .disabled(!navegador.podeAvancar)
                .accessibilityLabel("Avançar")

                TextField("Cole um link ou pesquise", text: $texto)
                    .keyboardType(.webSearch)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.go)
                    .focused($editando)
                    .onSubmit { navegador.abrir(texto) }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(Color(.secondarySystemBackground),
                                in: RoundedRectangle(cornerRadius: 9))

                if editando {
                    Button { texto = "" } label: {
                        Image(systemName: "xmark.circle.fill")
                    }
                    .accessibilityLabel("Limpar")
                } else {
                    Button { navegador.recarregarOuParar() } label: {
                        Image(systemName: navegador.carregando ? "xmark" : "arrow.clockwise")
                    }
                    .accessibilityLabel(navegador.carregando ? "Parar" : "Recarregar")

                    Button { navegador.alternarModoComputador() } label: {
                        Image(systemName: navegador.modoComputador ? "iphone" : "desktopcomputer")
                    }
                    .accessibilityLabel(navegador.modoComputador ? "Versão para celular" : "Versão para computador")
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)

            ZStack {
                VisaoWeb(webView: navegador.webView)
                if let erro = navegador.erro {
                    VStack(spacing: 10) {
                        Text("Não foi possível abrir o site").font(.headline)
                        Text(erro).font(.footnote).multilineTextAlignment(.center)
                        Button("Tentar de novo") { navegador.recarregarOuParar() }
                    }
                    .padding()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(Color(.systemBackground))
                }
            }
        }
        .clipped()
        .onAppear { texto = navegador.endereco }
        .onReceive(navegador.$endereco) { novo in
            if !editando { texto = novo }
        }
    }
}

// MARK: - Tela principal

struct TelaPrincipal: View {
    @StateObject private var cima = Navegador(chave: "site_cima", inicial: "https://www.youtube.com")
    @StateObject private var baixo = Navegador(chave: "site_baixo", inicial: "https://www.google.com")
    @AppStorage("proporcao") private var proporcao = 0.5

    private let alturaDivisor: CGFloat = 24

    var body: some View {
        GeometryReader { geo in
            let util = max(geo.size.height - alturaDivisor, 1)
            VStack(spacing: 0) {
                Painel(navegador: cima)
                    .frame(height: util * proporcao)
                divisor(util: util)
                Painel(navegador: baixo)
                    .frame(height: util * (1 - proporcao))
            }
            .coordinateSpace(name: "tela")
        }
        .background(Color(.systemBackground))
    }

    // Arraste para mudar o tamanho; toque duas vezes para voltar ao meio
    private func divisor(util: CGFloat) -> some View {
        ZStack {
            Color(.tertiarySystemBackground)
            Capsule()
                .fill(Color.secondary)
                .frame(width: 44, height: 5)
        }
        .frame(height: alturaDivisor)
        .contentShape(Rectangle())
        .onTapGesture(count: 2) {
            withAnimation { proporcao = 0.5 }
        }
        .gesture(
            DragGesture(minimumDistance: 2, coordinateSpace: .named("tela"))
                .onChanged { gesto in
                    let nova = (gesto.location.y - alturaDivisor / 2) / util
                    proporcao = Double(min(max(nova, 0.2), 0.8))
                }
        )
        .accessibilityLabel("Divisor das telas")
        .accessibilityAdjustableAction { direcao in
            switch direcao {
            case .increment: proporcao = min(proporcao + 0.1, 0.8)
            case .decrement: proporcao = max(proporcao - 0.1, 0.2)
            @unknown default: break
            }
        }
    }
}
