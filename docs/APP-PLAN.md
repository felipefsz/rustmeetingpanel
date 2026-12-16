# Plano de apps — desktop e celular

Pesquisa em 2026-12-14; estado em 2026-12-16 (pública 2.6.0, 2.7.0 em
desenvolvimento). **Fases 1–3 entregues**: janela do exe (wry/tao,
fechar destrói o webview), LAN opt-in com middleware de autenticação
e pareamento QR por papéis, remote mobile `/remote` + `/pair` + PWA.
Android: app **Kotlin/Compose nativo + WebView** (tela de conexão
nativa, controle é a `/remote` do PC intacta) foi implementado e
**funcionou** no celular do Andrey; está **pausado** por decisão dele
(painel primeiro). O scaffold Tauri em `apps/android/` fica guardado
como alternativa. Tauri desktop segue opção futura, só se a casca
atual ficar curta.

## O que o ArtCraft realmente é

O app principal do ArtCraft (storytold) é **Tauri** (Rust + frontend web); depois
ganharam um `artcraft-native` em **egui** puro, reusando as crates de API. Ou seja:
o visual bonito não veio de abandonar HTML — veio de design. E o caminho deles
confirma a nossa arquitetura: núcleo Rust separado da UI permite trocar a casca
depois sem reescrever a lógica.

## Desktop — comparação

| Opção | Reuso do frontend | Peso/RAM | Esforço | Tray/janela | Veredito |
|---|---|---|---|---|---|
| **Tauri 2** (WebView2) | 100% — painel/`/app` dentro da janela | instalador 2,5–10 MB; RAM 30–170 MB (Chromium do sistema) | baixo: casca nova, servidor vira thread/comando | tray, updater e plugins oficiais | **recomendado** |
| egui (eframe) | 0% — UI reescrita em Rust | exe ~10 MB, RAM baixa, startup imediato | alto; layout/estilo lutam contra o framework; look de ferramenta | tray manual | só se webview for vetado |
| Slint | 0% — DSL própria | pequeno, RAM baixa | alto; licença dual GPL/comercial; drag-and-drop de SO fraco | manual | não |
| Dioxus | parcial — UI em Rust estilo React, mesmo webview do Tauri | ~5 MB | médio-alto; mais jovem, sem modelo de capabilities | via tao/wry | não ganha do Tauri aqui |
| Wails | 100% | pequeno | médio | sim | é Go — troca o núcleo, não |
| Janela webview solta (wry/tao, já são deps do tray) | 100% | quase zero a mais | baixo-médio: janela própria apontando p/ 127.0.0.1 | já temos tray | **passo 1** |

Fontes: comparativos 2026 de frameworks Rust GUI (medições: Tauri 6,4 MiB stripped,
egui 10,5, Slint 13,2, Dioxus 4,9; RAM webview ~208 MiB vs nativo 79–109 MiB no
mesmo app de teste) e documentação Tauri 2 (mobile estável desde out/2024,
updater só desktop, iOS exige Mac/Xcode).

## Celular — comparação

| Opção | Reuso | Esforço | Limites | Veredito |
|---|---|---|---|---|
| **PWA** (manifest já existe) | 100% do painel responsivo | baixo: service worker, ícones, tela `/remote` enxuta | iOS: instalação manual, sem push confiável; LAN http = contexto não-seguro (service worker exige https ou localhost — na LAN pode não instalar) | **passo 1** |
| Tauri 2 mobile | mesmo frontend + núcleo Rust | médio: Android SDK; iOS só com Mac | plugins mobile incompletos; updater não; lojas exigem conta/assinatura | **guardado** (scaffold em `apps/android/`) |
| Flutter | 0% — Dart, UI nova | alto; segundo ecossistema | bonito e maduro, mas duplica tudo | não |
| **App nativo Kotlin/Compose + WebView** | controle reusa 100% da `/remote`; só conexão/pareamento são nativos | feito (ambiente de build Gradle, sem Rust) | duas superfícies p/ manter (casca Android + remote web) | **funcionou; pausado** |

Ponto crítico da PWA em LAN: `http://192.168.x.x:9387` não é secure context, então
service worker/instalação podem falhar no Android e falham no iOS. Mitigações:
(1) aceitar "atalho na tela inicial" sem SW; (2) HTTPS local com certificado
autoassinado (aviso no navegador, ruim); (3) app Android nativo (caminho que funcionou), que
resolve instalação, ícone e permissão de rede local de forma limpa. O pareamento
QR + sessão já feitos servem igual nos três caminhos.

## Recomendação

**Um frontend só, três cascas:** navegador (hoje) → janela desktop (wry agora,
Tauri 2 depois se precisar de instalador/updater oficial) → Android
Kotlin/Compose nativo com a `/remote` em WebView (funcionou, pausado;
scaffold Tauri guardado).
Nada de reescrever UI em egui/Slint/Flutter: o painel já é o produto, e cada
reescrita duplicaria manutenção para sempre.

## Fases

1. ✅ **Janela do exe (desktop, sem Tauri ainda)** — janela wry/tao com
   `/app` (status, semana ativa, pareamento QR, dispositivos,
   atualização); tray continua; fechar a janela **destrói** o webview
   (nada de Chromium residente junto ao OBS) e a tray recria sob demanda.
2. ✅ **LAN + pareamento de verdade** — middleware de autenticação
   (`auth.rs`), bind LAN opt-in desligado por padrão (ligar vale ao
   reiniciar), `/pair`, papéis ver (30 d) / operar (12 h) por rota;
   settings/upload/update/shutdown só no PC.
3. ✅ **Controle remoto web** — `/remote` enxuta reusando SSE + API,
   PWA (manifest + service worker só em contexto seguro; na LAN http
   vale o atalho na tela inicial, limite registrado abaixo).
4. **Tauri 2 desktop** — só se a janela wry ficar curta (instalador assinado,
   updater oficial, deep link). Servidor Rust vira crate compartilhada;
   frontend idêntico. Decisão com dados da fase 1.
5. ⏸️ **Android nativo (pausado)** — Kotlin/Compose + WebView da
   `/remote`, pareamento por QR; funcionou no aparelho do Andrey e
   aguarda retomada (tutorial, reconexão 1 toque, descoberta manual
   na LAN sob toque). Scaffold Tauri em `apps/android/` guardado como
   alternativa; iOS só com Mac disponível.

## Riscos

- WebView2 ausente em Windows velho: Tauri pode embutir runtime fixo (+~180 MB)
  ou baixar no instalador; wry solto depende do sistema. Windows 10/11 atual já traz.
- RAM do webview no PC fraco do OBS: janela de config fechada/minimizada não pode
  custar Chromium residente — medir na fase 1; se custar, destruir a janela ao
  fechar e recriar ao abrir.
- Loja de apps: distribuição fora da loja (APK direto) evita conta e revisão;
  iOS sem loja é inviável p/ usuário comum — por isso Android primeiro.

## Comparação com apps Rust conceituados (2026-12-14)

| App | Stack UI | Lição p/ Meeting Panel |
|---|---|---|
| ArtCraft | Tauri+React (principal) e egui nativo reusando crates | núcleo separado da casca; bonito ≠ abandonar web |
| Zed | GPUI próprio, GPU, 120fps | anos de time financiado; Windows tardio, a11y fraca; exagero p/ painel |
| Warp | framework GPU próprio | idem Zed; velocidade de terminal não é nosso gargalo |
| Lapce | Floem/wgpu | reescrever UI = anos em 0.x; aviso contra big-bang |
| Alacritty/WezTerm | render GPU próprio, sem widgets | ótimos p/ grade de texto, inúteis p/ formulários/cards |
| Rerun | egui immediate-mode | prova egui profissional, mas look de ferramenta e layout manual |
| Tauri famosos (Yaak, Hoppscotch, Spacedrive, AppFlowy) | webview do sistema + Rust | instalador pequeno, tray/updater/mobile oficiais; RAM webview é o custo |
| Slint | DSL própria, 1.x, Android/iOS | melhor nativo desenhado, mas reescreve UI e licença dual |
| Iced | Elm, wgpu | sem mobile, a11y fraca, 0.x |
| Dioxus | React em Rust, mesmo wry/tao do Tauri | mesma RAM do Tauri sem ecossistema dele; só ganha se quiser UI em Rust |

Threads/Meta: beleza e velocidade vêm de design system (Astryx/StyleX) + produto,
não de framework exótico — já estamos nesse caminho no frontend.

**Veredito:** o modelo ArtCraft (núcleo Rust + UI web em casca fina) é o melhor
para nós, não por ser ArtCraft, mas porque reusa 100% do painel, mantém um só
frontend p/ desktop+celular e o custo (RAM webview) só existe com a janela
aberta. Nativo GPU (GPUI/egui/Slint) só se o webview reprovar no PC com OBS —
e aí seria janela de config em egui, nunca reescrever o painel.

Fontes: github.com/storytold/artcraft-services; ruststudio.org/rust-gui-framework-comparison;
goldstrikearch.github.io/rust-gui-desktop-ecosystem-state; rerun ARCHITECTURE.md;
betterstack.com/community/guides/ai/astryx-meta-design-system.

## Decisão de framework mobile (2026-12-16)

Pesquisados Expo, Capacitor, Flutter e Tauri mobile. **Expo não é o ideal**: é grátis (MIT; EAS em nuvem tem limite grátis), mas não reaproveita nosso HTML/CSS/JS — exigiria reescrever as telas em React Native e manter duas interfaces. Flutter idem (Dart). **Caminho escolhido: Tauri 2 mobile** — reaproveita 100% do remote/app atual, núcleo Rust (mesma stack), scaffold já no repo, Android+iOS do mesmo código, custo zero com build local. Capacitor fica como alternativa se plugin nativo faltar no Tauri. App segue pausado até Andrey liberar (Camada 6).
