# Remote Android nativo — padrões dos grandes apps e plano refinado

Pesquisa 2026-12-20 a pedido do Andrey: olhar como Muse, apps Meta,
Google, Discord e os principais da Play Store são feitos (só o que é
público/observável — stack interna não pública não é afirmada) e o que
faz sentido pro Meeting Panel. Escopo atual: Windows, Linux e APK
Android; iOS depois.

**Estado 2027-01-02: remote nativo entregue em blocos (até o 42)** em
`apps/android-native/` — telas Início/Roteiro/Mídias/Partes/Mais
100% Compose sem WebView (`/remote` só reserva), Atualizar visível com
animação de instalação, preview de mídia, long-press, animações sem
bounce, tablet, timer na notificação, troca de congregação p/ operar,
QR/deep link, onboarding/termos, circuito automático, relatório em
PDF, Histórico e ritmo (bloco 38), busca rápida/só-temporizador/
atalhos (39), widget/volume (40), prévia aproximada do overlay
(41) e lacunas do ZIP — idioma em toda folha/diálogo, cabeçalho
padrão e pull-to-refresh em Partes/Mídias (42). CI: run 229 é a
do bloco 42 (só baixar com verde conferido; APK debug-signed). Assinatura definitiva: passo dele em
`apps/android-native/KEYSTORE.md` (nenhuma chave definitiva no repo).

## Decisão de base (críticos seniores, 2026-12-20)

**Kotlin/Compose 100% nativo** atualizando `apps/android-native` (o app
da IA do Google que já funcionou no celular dele), removendo a WebView
do controle. Scores: engenharia 7,7 · design 9,3 · UI/UX 9,2 — lidera
porque teclado, voltar, gestos e TalkBack já vêm certos da plataforma.
Slint fica no desktop (no celular ainda é jovem em teclado/gestos/
acessibilidade); núcleo Rust no celular resolve problema que quase não
existe (a lógica pesada está no servidor do PC). Condição: módulos
separados estilo KMP-ready, pra o iOS futuro não exigir reescrever.
Preço honesto: cada função do remote é escrita duas vezes (web +
Android). Isto supera a decisão Tauri mobile de 2026-12-16 em
`APP-PLAN.md` para o remote; o scaffold Tauri segue guardado.

## O que copiar de cada um (e o que não copiar)

| Referência | Copiar | Não copiar |
|---|---|---|
| **Muse / apps Meta** | Barra inferior flutuante em pílula, botões redondos, sheets arrastáveis, estado preservado por aba, skeleton, ação primária no alcance do polegar | Densidade de rede social, feed infinito, badges de engajamento |
| **Instagram** | Pílula flutuante sobre o conteúdo, seleção com indicador que desliza, barra que se adapta ao contexto (some/encolhe rolando, volta ao rolar pra cima), blur progressivo sob a barra | Só ícones sem rótulo (operador voluntário precisa de texto), gestos escondidos como único caminho |
| **WhatsApp** | Barra flutuante que encolhe rolando e expande de volta, edge-to-edge de verdade, seleção circular na cor do tema | Remover rótulos das abas, aba de IA, rollout sem opção |
| **Discord** | 4 destinos claros no rodapé, busca forte, tema OLED, abrir rápido e cache local, notificações acionáveis (tocar leva direto ao ponto) | Separar áreas que o usuário pensa juntas (eles mesmos desfizeram), saturação/contraste agressivos |
| **Google / Material 3 Expressive** | Floating toolbar, botões em pílula com morph ao apertar, motion por springs, título grande que colapsa, rail em tela larga/tablet, predictive back | Bounce exagerado (regra do Andrey: sem bounce), forma expressiva em tudo — um herói por tela |
| **Samsung One UI** | Blur translúcido leve, barras flutuantes arredondadas, busca/ações embaixo (polegar), Now Bar → nosso chip "no ar" | Transparência pesada que prejudica leitura, animações rígidas |
| **JW Library** | Leitura limpa, hierarquia tipográfica calma, funciona offline, respeito ao conteúdo | Navegação datada, pouca animação/feedback |
| **Spotify/YouTube** | Mini-player persistente → nossa barra "mídia no ar" com seek/volume sempre à mão; container transform card→detalhe | Autoplay, recomendações, anúncios |
| **Telegram** | Long-press com haptic e menu contextual, swipe com significado claro, velocidade percebida | Gestos como único caminho pra ação crítica |
| **Astryx (Meta, público)** | Tokens sim, componentes não: Astryx é React/StyleX web (beta, MIT, 150+ componentes); gerar o tema Compose dos mesmos tokens do painel, paleta preservada | Tentar rodar Astryx no Android; depender de beta em mudança rápida |

Liquid glass: no Android não existe o vidro da Apple; o equivalente
honesto é pílula translúcida com blur real só nas barras flutuantes
(Haze ou RenderEffect), fallback sólido, opção "reduzir
transparência" e glass **nunca** no conteúdo. Instagram no Android usa
pílula sólida sem blur — prova de que forma + movimento importam mais
que o vidro.

## Arquitetura

- `core/` — API + SSE, pareamento, reconexão com backoff, estado da
  reunião; sem dependência de Android (KMP-ready pro iOS futuro).
- `ui/` — Compose, tema gerado dos tokens do painel (paleta intacta),
  barra flutuante glass, abas **Início · Partes · Mídias/Lower · Mais**.
- `system/` — tile QS, widget, notificação ao vivo ("no ar" + próxima
  parte), biometria; parte já existe no app atual.
- `update/` — self-update (abaixo).
- Servidor já está pronto pra nativo (SSE, sessão por papel, comandos
  operate); nenhuma rota nova obrigatória. `capabilities` no servidor
  liga/desliga função sem novo APK.

## Telas e comportamento

- **Teclado**: edge-to-edge + `imePadding` — campo e barra de ação
  sobem junto com o teclado, animados em sincronia (queixa atual do
  WebView resolvida na raiz).
- **Voltar**: predictive back — fecha teclado/modal/sheet antes de
  sair; na raiz, minimiza em vez de matar. Sair e voltar **não
  recarrega**: estado por aba preservado, SSE reconecta sozinho.
- **Animação**: springs do Material 3 Expressive com amortecimento
  alto (suave, **sem bounce**, regra do Andrey), fade-through entre
  abas, container transform card→detalhe, indicador da barra
  deslizando, morph de forma ao apertar botão primário. Respeitar
  "reduzir movimento" do sistema.
- **Acessibilidade**: TalkBack com nome + estado ("no ar") sem roubar
  foco, alvos ≥48dp, rótulos de texto nas abas, contraste AA também
  sobre o glass (opacidade mínima garantida).
- **Tablet/larga**: rail lateral no lugar da barra flutuante,
  lista+detalhe lado a lado.

## Self-update (igual painel/app desktop)

Canais **Estável / Teste / Alpha**, APK + SHA-256 na mesma release,
conferência fail-closed antes de instalar, `PackageInstaller`, aviso
discreto com "Novidades", nunca atualizar durante reunião, download
só Wi-Fi por padrão. Bloco 14: canal e "verificar agora" alcançáveis nas
configurações (tela inicial e sessão), aviso também dentro da sessão
(fora da reunião), check ao abrir/retornar e periódico de 6 h com o app
aberto, "Depois" reavisa em 3 dias; o painel web ganhou o mesmo aviso
automático por toast com "Baixar e instalar" (confirmação, nunca
durante a reunião). `versionCode` monotônico por build em todos os
canais (`MP_BUILD_SEQ=${{ github.run_number }}`, contrato em
`apps/android-native/KEYSTORE.md`) e **sem oferta de downgrade** (o
Android recusa versionCode menor): voltar de Teste/Alpha ao Estável
acontece na próxima estável maior, ou reinstalando manualmente. O gate
de reunião conta timer pausado/esperando e parte ativa, e é revalidado
depois do download, antes do commit. **Ponto crítico: assinatura** — keystore própria
do Andrey fora do repo, com backup; decidir trocar o `applicationId`
agora, antes de distribuir (exige reinstalar uma vez). Perder a chave
= todos reinstalam. Sem novo APK (~90% das mudanças): conteúdo,
programa, mídias, textos, feature flags e o `/remote` web inteiro.
Com APK: telas/gestos/permissões novos. Nada de OTA de código.

## Fases

0. Fundação: keystore, R8, enxugar libs, CI Android, meta ≤15 MB.
   **Feito** (R8+shrink, libs enxugadas, assinatura fora do repo);
   CI Android e keystore dependem do passo do Andrey (`KEYSTORE.md`).
1. Self-update com canais. **Feito** (contrato de asset/artefato no
   `KEYSTORE.md`; banner discreto some durante a reunião).
2. Shell nativo glass com WebView atrás (transição segura). **Feito**
   (barra dirige as abas web existentes; Mais nativa; Mídias/Lower com
   segmento; voltar hierárquico/minimiza; teclado esconde a barra).
3. Telas nativas 1:1 com o painel; WebView sai. **Feito** (blocos 1–36).
4. Polimento: widget entregue (bloco 40), prévia aproximada do overlay (bloco 41), idioma/cabeçalho/pull-to-refresh (bloco 42); TalkBack auditado em aparelho segue aberto;
   tile, notificação ao vivo e tablet entregues.
5. iOS futuro via KMP/Compose Multiplatform — decisão dele.

## Blocos 9–10

Bloco 9: UI/UX, ícone One UI, assinatura de teste estável. Bloco 10:
porte Google AI Studio corrigido (modularização, contraste WCAG,
barra "No ar", QR gerado via ZXing, fontes Noto, filtros), APK
release ~3,2 MB, ML Kit via Play Services e Rust atual mantidos.
Decisão tomada (bloco 11, Andrey): `/api/settings`, `/api/program` e
`/api/meeting-type` liberadas para quem opera, com allowlist mínima de
chaves ao vivo em settings; só-ver continua barrado e o restante
(LAN/OBS/autostart/cache/reset, perfis, upload, backup) segue só no PC.

## Ideias extras (pra ele escolher, não implementadas)

QR de presença, Wear OS.
(Entregues depois: só-temporizador e vibração no bloco 39;
widget e botões de volume no bloco 40; prévia aproximada do
overlay em miniatura no bloco 41; pull-to-refresh em
Partes/Mídias, idioma protegido em toda folha/diálogo e
cabeçalho padrão de folha no bloco 42.)
