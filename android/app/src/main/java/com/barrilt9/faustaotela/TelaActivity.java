package com.barrilt9.faustaotela;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Message;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Dois navegadores na mesma tela, com um divisor que pode ser arrastado. */
public class TelaActivity extends Activity {
    private static final int FUNDO = 0xFF10141B, BARRA = 0xFF1A202B, CAMPO = 0xFF262E3C;
    private static final int TEXTO = 0xFFEEF2F8, SUAVE = 0xFF9AA7BA, COR = 0xFFFFB347;
    private static final int PEDIR_ARQUIVO = 1, PEDIR_PERMISSAO = 2, PEDIR_GRAVAR = 3;

    private SharedPreferences dados;
    private FrameLayout raiz;
    private LinearLayout colunas;
    private Painel cima, baixo, ultimo;
    private float proporcao;

    private View telaCheia;
    private WebChromeClient.CustomViewCallback fecharTelaCheia;
    private ValueCallback<Uri[]> arquivoPendente;
    private PermissionRequest permissaoPendente;
    private Runnable baixarPendente;

    @Override
    protected void onCreate(Bundle estado) {
        super.onCreate(estado);
        dados = getSharedPreferences("faustao_tela", MODE_PRIVATE);
        proporcao = dados.getFloat("proporcao", 0.5f);

        raiz = new FrameLayout(this);
        raiz.setBackgroundColor(FUNDO);
        colunas = new LinearLayout(this);
        colunas.setOrientation(LinearLayout.VERTICAL);
        raiz.addView(colunas, new FrameLayout.LayoutParams(-1, -1));

        cima = new Painel("cima", "https://m.youtube.com/");
        baixo = new Painel("baixo", "https://www.google.com/");
        ultimo = cima;
        colunas.addView(cima.caixa);
        colunas.addView(criarDivisor(), new LinearLayout.LayoutParams(-1, dp(26)));
        colunas.addView(baixo.caixa);
        dividir(proporcao);

        // Respeita barra de status, recorte da câmera, barra de navegação e teclado
        raiz.setOnApplyWindowInsetsListener((v, in) -> {
            if (telaCheia != null) {
                v.setPadding(0, 0, 0, 0);
            } else if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets b = in.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(b.left, b.top, b.right, b.bottom);
                return WindowInsets.CONSUMED;
            } else {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(),
                        in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            }
            return in.consumeSystemWindowInsets();
        });
        setContentView(raiz);
        raiz.requestFocus();

        cima.abrir(inicial("cima", cima));
        baixo.abrir(inicial("baixo", baixo));

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0, this::voltar);
        }
    }

    private String inicial(String lado, Painel p) {
        String pedido = getIntent().getStringExtra(lado);
        return pedido != null ? pedido : dados.getString("site_" + lado, p.padrao);
    }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void dividir(float p) {
        proporcao = Math.max(0.15f, Math.min(0.85f, p));
        cima.caixa.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, proporcao));
        baixo.caixa.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1 - proporcao));
    }

    @SuppressLint("ClickableViewAccessibility")
    private View criarDivisor() {
        FrameLayout d = new FrameLayout(this);
        d.setContentDescription("Divisor das telas. Arraste para mudar o tamanho, toque duas vezes para voltar ao meio");
        View alca = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(COR);
        g.setCornerRadius(dp(3));
        alca.setBackground(g);
        d.addView(alca, new FrameLayout.LayoutParams(dp(52), dp(5), Gravity.CENTER));
        d.setOnTouchListener(new View.OnTouchListener() {
            float inicioY; boolean moveu; long toque;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        inicioY = e.getRawY(); moveu = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getRawY() - inicioY) > dp(4)) moveu = true;
                        if (moveu) {
                            int[] pos = new int[2];
                            colunas.getLocationOnScreen(pos);
                            float util = colunas.getHeight() - v.getHeight();
                            if (util > 0) dividir((e.getRawY() - pos[1] - v.getHeight() / 2f) / util);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moveu) {
                            if (e.getEventTime() - toque < 350) dividir(0.5f);
                            toque = e.getEventTime();
                        }
                        dados.edit().putFloat("proporcao", proporcao).apply();
                        return true;
                }
                return true;
            }
        });
        return d;
    }

    // ---- Botão voltar: volta no último lado usado ----

    private void voltar() {
        if (telaCheia != null) { sairTelaCheia(); return; }
        if (ultimo.web.canGoBack()) { ultimo.web.goBack(); return; }
        moveTaskToBack(true);
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() { voltar(); }

    // ---- Vídeo em tela cheia ----

    private void entrarTelaCheia(View v, WebChromeClient.CustomViewCallback cb) {
        if (telaCheia != null) { cb.onCustomViewHidden(); return; }
        telaCheia = v;
        fecharTelaCheia = cb;
        v.setBackgroundColor(Color.BLACK);
        colunas.setVisibility(View.INVISIBLE);
        raiz.addView(v, new FrameLayout.LayoutParams(-1, -1));
        barrasDoSistema(false);
    }

    private void sairTelaCheia() {
        if (telaCheia == null) return;
        raiz.removeView(telaCheia);
        telaCheia = null;
        colunas.setVisibility(View.VISIBLE);
        barrasDoSistema(true);
        WebChromeClient.CustomViewCallback cb = fecharTelaCheia;
        fecharTelaCheia = null;
        if (cb != null) cb.onCustomViewHidden();
    }

    private void barrasDoSistema(boolean mostrar) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if (mostrar) c.show(WindowInsets.Type.systemBars()); else c.hide(WindowInsets.Type.systemBars());
            }
        } else {
            raiz.setSystemUiVisibility(mostrar ? 0 : View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        raiz.requestApplyInsets();
    }

    // ---- Câmera e microfone: o site só usa se a pessoa permitir ----

    private void perguntarPermissao(PermissionRequest pedido) {
        List<String> nomes = new ArrayList<>();
        for (String r : pedido.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) nomes.add("a câmera");
            else if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) nomes.add("o microfone");
            else if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(r) && pedido.getResources().length == 1) {
                pedido.grant(new String[]{r}); // vídeo protegido
                return;
            }
        }
        if (nomes.isEmpty() || permissaoPendente != null) { pedido.deny(); return; }
        permissaoPendente = pedido;
        new AlertDialog.Builder(this)
                .setMessage(pedido.getOrigin().getHost() + " quer usar " + String.join(" e ", nomes) + ".")
                .setPositiveButton("Permitir", (d, w) -> {
                    List<String> faltam = new ArrayList<>();
                    for (String a : permissoesAndroid(pedido))
                        if (checkSelfPermission(a) != PackageManager.PERMISSION_GRANTED) faltam.add(a);
                    if (faltam.isEmpty()) concluirPermissao();
                    else requestPermissions(faltam.toArray(new String[0]), PEDIR_PERMISSAO);
                })
                .setNegativeButton("Bloquear", (d, w) -> negarPermissao())
                .setOnCancelListener(d -> negarPermissao())
                .show();
    }

    private List<String> permissoesAndroid(PermissionRequest p) {
        List<String> l = new ArrayList<>();
        for (String r : p.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) l.add(Manifest.permission.CAMERA);
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) l.add(Manifest.permission.RECORD_AUDIO);
        }
        return l;
    }

    private void negarPermissao() {
        if (permissaoPendente != null) permissaoPendente.deny();
        permissaoPendente = null;
    }

    private void concluirPermissao() {
        PermissionRequest p = permissaoPendente;
        permissaoPendente = null;
        if (p == null) return;
        List<String> ok = new ArrayList<>();
        for (String r : p.getResources()) {
            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)
                    && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) ok.add(r);
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)
                    && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) ok.add(r);
        }
        if (ok.isEmpty()) p.deny(); else p.grant(ok.toArray(new String[0]));
    }

    @Override
    public void onRequestPermissionsResult(int codigo, String[] nomes, int[] respostas) {
        if (codigo == PEDIR_PERMISSAO) concluirPermissao();
        if (codigo == PEDIR_GRAVAR) {
            if (respostas.length > 0 && respostas[0] == PackageManager.PERMISSION_GRANTED && baixarPendente != null)
                baixarPendente.run();
            baixarPendente = null;
        }
    }

    // ---- Enviar e baixar arquivos ----

    @Override
    protected void onActivityResult(int codigo, int resultado, Intent dadosRetorno) {
        if (codigo == PEDIR_ARQUIVO && arquivoPendente != null) {
            Uri[] r = null;
            if (resultado == RESULT_OK && dadosRetorno != null) {
                if (dadosRetorno.getClipData() != null) {
                    r = new Uri[dadosRetorno.getClipData().getItemCount()];
                    for (int i = 0; i < r.length; i++) r[i] = dadosRetorno.getClipData().getItemAt(i).getUri();
                } else r = WebChromeClient.FileChooserParams.parseResult(resultado, dadosRetorno);
            }
            arquivoPendente.onReceiveValue(r);
            arquivoPendente = null;
        }
    }

    private void baixar(String url, String agente, String disposicao, String tipo) {
        if (!URLUtil.isNetworkUrl(url)) { avisar("Não dá para baixar este arquivo aqui"); return; }
        Runnable fazer = () -> {
            try {
                String nome = URLUtil.guessFileName(url, disposicao, tipo);
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                String biscoitos = CookieManager.getInstance().getCookie(url);
                if (biscoitos != null) r.addRequestHeader("Cookie", biscoitos);
                r.addRequestHeader("User-Agent", agente);
                r.setMimeType(tipo);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, nome);
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                avisar("Baixando " + nome);
            } catch (RuntimeException e) { avisar("Não foi possível baixar"); }
        };
        if (Build.VERSION.SDK_INT <= 28
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            baixarPendente = fazer;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, PEDIR_GRAVAR);
        } else fazer.run();
    }

    private void avisar(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

    @Override protected void onPause() { CookieManager.getInstance().flush(); super.onPause(); }

    @Override
    protected void onDestroy() {
        cima.web.destroy();
        baixo.web.destroy();
        super.onDestroy();
    }

    /** Link completo, domínio ("youtube.com") ou texto para pesquisar. */
    static String paraUrl(String t) {
        t = t.trim();
        if (t.isEmpty()) return null;
        if (t.matches("(?i)^https?://\\S+$")) return t;
        if (t.matches("(?i)^[^\\s/?#@:]+\\.[a-z]{2,}(:\\d+)?([/?#]\\S*)?$")) return "https://" + t;
        return "https://www.google.com/search?q=" + Uri.encode(t);
    }

    // ---- Uma metade da tela ----

    private class Painel {
        final String lado, padrao;
        final LinearLayout caixa = new LinearLayout(TelaActivity.this);
        final EditText campo = new EditText(TelaActivity.this);
        final WebView web = new WebView(TelaActivity.this);
        final ProgressBar progresso = new ProgressBar(TelaActivity.this, null, android.R.attr.progressBarStyleHorizontal);
        final ImageButton voltar, avancar, recarregar, modo;
        final String agenteCelular;
        boolean computador, carregando;

        @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
        Painel(String lado, String padrao) {
            this.lado = lado;
            this.padrao = padrao;
            computador = dados.getBoolean("computador_" + lado, false);
            caixa.setOrientation(LinearLayout.VERTICAL);

            LinearLayout barra = new LinearLayout(TelaActivity.this);
            barra.setGravity(Gravity.CENTER_VERTICAL);
            barra.setBackgroundColor(BARRA);
            voltar = botao(R.drawable.ic_voltar, "Voltar", v -> web.goBack());
            avancar = botao(R.drawable.ic_avancar, "Avançar", v -> web.goForward());
            recarregar = botao(R.drawable.ic_recarregar, "Recarregar", v -> { if (carregando) web.stopLoading(); else web.reload(); });
            modo = botao(R.drawable.ic_computador, "Versão para computador", v -> trocarModo());

            campo.setHint("Digite um site ou pesquise");
            campo.setContentDescription("Site ou pesquisa da tela de " + lado);
            campo.setHintTextColor(SUAVE);
            campo.setTextColor(TEXTO);
            campo.setTextSize(15);
            campo.setSingleLine();
            campo.setSelectAllOnFocus(true);
            campo.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            campo.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            campo.setPadding(dp(12), 0, dp(12), 0);
            GradientDrawable g = new GradientDrawable();
            g.setColor(CAMPO);
            g.setCornerRadius(dp(10));
            campo.setBackground(g);
            campo.setOnEditorActionListener((v, acao, e) -> {
                if (e != null && e.getAction() != 0) return true;
                abrir(campo.getText().toString());
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(campo.getWindowToken(), 0);
                web.requestFocus();
                return true;
            });
            campo.setOnFocusChangeListener((v, tem) -> { if (tem) ultimo = this; else if (web.getUrl() != null) campo.setText(web.getUrl()); });

            barra.addView(voltar);
            barra.addView(avancar);
            barra.addView(campo, new LinearLayout.LayoutParams(0, dp(38), 1));
            barra.addView(recarregar);
            barra.addView(modo);
            caixa.addView(barra, new LinearLayout.LayoutParams(-1, dp(50)));
            progresso.setProgressTintList(android.content.res.ColorStateList.valueOf(COR));
            caixa.addView(progresso, new LinearLayout.LayoutParams(-1, dp(3)));
            caixa.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));

            WebSettings s = web.getSettings();
            // Identifica-se como navegador, e não como página dentro de outro app
            agenteCelular = s.getUserAgentString().replace("; wv", "").replaceFirst("Version/\\d+\\.\\d+ ", "");
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
            s.setSupportZoom(true);
            s.setBuiltInZoomControls(true);
            s.setDisplayZoomControls(false);
            s.setSupportMultipleWindows(true);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true); // logins feitos por outro site
            aplicarModo();

            web.setOnTouchListener((v, e) -> { ultimo = this; return false; });
            web.setDownloadListener((url, agente, disp, tipo, tam) -> baixar(url, agente, disp, tipo));
            web.setWebViewClient(new Cliente());
            web.setWebChromeClient(new Janela());
            atualizar();
        }

        ImageButton botao(int icone, String nome, View.OnClickListener acao) {
            ImageButton b = new ImageButton(TelaActivity.this);
            b.setImageResource(icone);
            b.setContentDescription(nome);
            b.setBackgroundResource(ondinha());
            b.setLayoutParams(new LinearLayout.LayoutParams(dp(42), dp(48)));
            b.setOnClickListener(v -> { ultimo = this; acao.onClick(v); });
            return b;
        }

        int ondinha() {
            android.util.TypedValue v = new android.util.TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, v, true);
            return v.resourceId;
        }

        void abrir(String texto) {
            String url = paraUrl(texto);
            if (url != null) { campo.setText(url); web.loadUrl(url); }
        }

        /** Alguns sites, como o WhatsApp Web, só funcionam na versão para computador. */
        void trocarModo() {
            computador = !computador;
            dados.edit().putBoolean("computador_" + lado, computador).apply();
            aplicarModo();
            web.reload();
        }

        void aplicarModo() {
            String a = agenteCelular;
            if (computador) a = a.replaceFirst("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)").replace(" Mobile ", " ");
            web.getSettings().setUserAgentString(a);
            modo.setImageResource(computador ? R.drawable.ic_celular : R.drawable.ic_computador);
            modo.setContentDescription(computador ? "Versão para celular" : "Versão para computador");
        }

        void atualizar() {
            voltar.setEnabled(web.canGoBack());
            voltar.setAlpha(web.canGoBack() ? 1 : .3f);
            avancar.setEnabled(web.canGoForward());
            avancar.setAlpha(web.canGoForward() ? 1 : .3f);
            recarregar.setImageResource(carregando ? R.drawable.ic_parar : R.drawable.ic_recarregar);
            recarregar.setContentDescription(carregando ? "Parar" : "Recarregar");
            progresso.setVisibility(carregando ? View.VISIBLE : View.INVISIBLE);
        }

        class Cliente extends WebViewClient {
            @Override public void onPageStarted(WebView v, String url, Bitmap i) { carregando = true; atualizar(); }
            @Override public void onPageFinished(WebView v, String url) { carregando = false; atualizar(); }

            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean recarga) {
                if (!campo.hasFocus()) campo.setText(url);
                if (URLUtil.isNetworkUrl(url)) dados.edit().putString("site_" + lado, url).apply();
                atualizar();
            }

            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String esquema = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
                if (esquema.equals("http") || esquema.equals("https") || esquema.equals("about")
                        || esquema.equals("blob") || esquema.equals("data")) return false;
                if (esquema.equals("intent")) {
                    // "Abrir no app": continua no navegador quando o site oferece um endereço
                    try {
                        String alt = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url");
                        if (alt != null && URLUtil.isNetworkUrl(alt)) v.loadUrl(alt);
                    } catch (java.net.URISyntaxException ignorado) { }
                    return true;
                }
                if (!r.hasGesture() || esquema.equals("file") || esquema.equals("content") || esquema.equals("javascript")) return true;
                // tel:, mailto:, whatsapp: e parecidos abrem no app certo
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE));
                } catch (ActivityNotFoundException | SecurityException e) { avisar("Nenhum app para abrir este link"); }
                return true;
            }

            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                recreate(); // o Android encerrou a página, em geral por falta de memória
                return true;
            }
        }

        class Janela extends WebChromeClient {
            @Override public void onProgressChanged(WebView v, int p) { progresso.setProgress(p); }
            @Override public void onShowCustomView(View v, CustomViewCallback cb) { entrarTelaCheia(v, cb); }
            @Override public void onHideCustomView() { sairTelaCheia(); }
            @Override public void onPermissionRequest(PermissionRequest p) { perguntarPermissao(p); }
            @Override public void onPermissionRequestCanceled(PermissionRequest p) { if (permissaoPendente == p) permissaoPendente = null; }

            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (arquivoPendente != null) arquivoPendente.onReceiveValue(null);
                arquivoPendente = cb;
                Intent i = p.createIntent();
                if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(i, PEDIR_ARQUIVO); }
                catch (ActivityNotFoundException e) { arquivoPendente = null; return false; }
                return true;
            }

            // Link que abriria uma nova aba abre na mesma metade
            @Override public boolean onCreateWindow(WebView v, boolean dialogo, boolean gesto, Message m) {
                if (!gesto) return false;
                WebView temp = new WebView(TelaActivity.this);
                temp.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView t, WebResourceRequest r) {
                        if (URLUtil.isNetworkUrl(r.getUrl().toString())) web.loadUrl(r.getUrl().toString());
                        t.post(t::destroy);
                        return true;
                    }
                });
                ((WebView.WebViewTransport) m.obj).setWebView(temp);
                m.sendToTarget();
                return true;
            }
        }
    }
}
