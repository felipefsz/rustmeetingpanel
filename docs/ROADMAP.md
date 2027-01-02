# Roteiro — Meeting Panel (pública v2.7.0; código v2.8.0 em desenvolvimento)

Atualizado 2027-01-02 (v2.7.0 publicada; 2.8.0 em desenvolvimento, ainda não publicada; CI: run 229 é a do bloco 42, só baixar com verde conferido). Rust oficial na `main`, PS1 legado em `legacy/ps1/`. Camadas 0–5 fechadas no essencial. Funcional primeiro; remote Android nativo Kotlin/Compose ativo (`/remote` web só como reserva).

Versão (SemVer disciplinado, como praticado): minor ao fechar
camada ou bloco substancial — 2.1 = Camada 1 (não publicada separada),
2.2 fechou as Camadas 2–4, 2.3/2.4/2.5 foram blocos substanciais;
patch para correções e microatualizações; major só quebrando
contrato/formato. Não pular número nas releases; push sem release não
sobe versão.

## Camada 0 — Correções imediatas (v2.0.1)
- [x] Token de pareamento sem fallback previsível: CSPRNG falhou, falhar
      fechado (src/pairing.rs), sem emitir token.
- [x] README/docs sem contradição pós-corte (oficial = Rust; PS1 legado).
- [x] Apagar branch rust-migration e PS1 duplicado da raiz no GitHub.
- [x] Release legada v1.1.0-ps1 publicada (sem marcar latest).

## Camada 1 — Confiabilidade do núcleo
- [x] Teto de conexões SSE global (64) + por IP (8; loopback 32).
- [x] Varredura de .part no boot + quota em bytes (cacheMaxGb, padrão 8).
- [x] Playlist em streaming via disco + progresso no envio.
- [x] CI de frontend: check JS/i18n/encoding/layout em todo push.
- [x] cargo-deny como job no CI. [x] Dependabot semanal.
- [x] Soak acelerado (tests/soak.cjs, RSS/FD). [ ] Soak 2h pré-release.
- [x] Backup/restore com resumo, undo e sem segredos.
- [x] Diagnóstico copiável redigido. [x] Log de arranque estruturado.

## Camada 2 — Domínio correto
- [x] Selo único no calendário: Celebração, assembleia A/B e congresso
      (hub por circuito/UF), visita do viajante manual.
- [x] Busca de congregação por nome (hub) nas configurações; ID exibido.
- [x] Texto do ano e diário com cache offline; diário velho marcado.
- [x] Semana ativa automática com virada segura (só sem timer/overlay).
- [ ] Regras de tempo por tipo de parte (adiado: baixo valor, críticos).

## Camada 2 — extras do hub (2026-12-15)
- [x] Horários oficiais da congregação (meeting-search) + aviso de mudança.
- [x] Memorial: data oficial do hub com cache + data manual por perfil
      como fallback fora de época (oficial futura tem precedência).
- [x] Validar idioma via hub `languages` (cache semanal, aviso discreto
      em Fontes se divergir, nunca bloqueia). [x] Conferir congregação
      salva por guid (v2.4.0).

## Camada 3 — Interface e operação
- [x] Alvos >=44px no caminho ao vivo; foco visível e atalhos já existiam.
- [x] Contraste AA e zoom 200% auditados (tests/a11y-audit.cjs: 15,51:1, sem overflow).
- [x] Regressão visual do painel (tests/visual-kit.cjs + baseline).
- [x] Primeira execução: dica com ação para configurar congregação/circuito.
- [x] Hierarquia única de status: Pronto / Atualizando / Cache / Falhou.
- [x] Ações destrutivas com confirmação (excluir mídia) e undo de restore.
- [x] Modo ensaio existiu até a 2.6.0; removido da UI na 2.7.0 (backend oculto).
- [x] Relatório pós-reunião copiável: planejado vs real agregado.

## Camada 4 — Integrações
- [x] OBS: cenas por papel, reconexão com backoff 5→60s, status no painel.
- [x] Stream Deck via `POST /api/action` local (docs/STREAM-DECK.md). Atalho global: sem dep nova por ora.
- [x] API de papel/expiração da sessão (`GET /api/session`).
- [x] Descoberta do PC na LAN (mDNS) opt-in, pareamento continua QR.
- [ ] HTTPS na LAN: adiado (críticos: fricção > ganho; TTL curto mitiga).

## Camada 5 — Distribuição (tudo sem custo, decisão 2026-12-15)
- [x] Caminho gratuito documentado (docs/DISTRIBUTION.md): sem
      certificado pago; SmartScreen mitigado com explicação na página
      de download e checksum (atestação do GitHub ainda não existe
      no workflow — futuro/manual, ver docs/DISTRIBUTION.md). SignPath gratuito
      para open source fica como possibilidade futura, sem garantia.
- [x] Instalador Windows NSIS por usuário (packaging/meetingpanel.nsi).
- [x] Pacote Linux .deb (scripts/package-deb.sh) e AppImage
      (scripts/package-appimage.sh) além do binário solto.
- [x] CHANGELOG por versão. [x] Canais de self-update: Estável,
      Teste (pre-release, v2.6.0) e Alpha (build do Actions, v2.7.0),
      backup antes do primeiro apply não-estável; automação por tag é
      texto pronto em docs/DISTRIBUTION.md para colar no workflow.
- [x] Página de download PT+EN (docs/download.html) com botões
      diretos, requisitos e aviso não-oficial; prints reais via
      scripts/screenshots.cjs (assets da release, fora do repo).

## Bloco v2.7.0 (publicada)
- [x] Cânticos na timeline (tempo desde o play, último encerra, sem
      duplicar inicial, nomenclatura "Cântico N. Nome"), preview
      sincronizado com o overlay, mídias ao trocar de semana, cache
      compartilhado entre congregações, vídeo sem legenda preferido.
- [x] Mobile/app quase 1:1 (Mostrar mídias, lower thirds editáveis,
      cântico inicial, botões flutuantes, preview no remote), semanas
      atípicas marcadas no calendário com fluxo de confirmação, datas
      de assembleia/Celebração/congresso automáticas do hub, WOL
      atualiza ao iniciar, configurações reorganizadas.
- [x] Canal Alpha (build do Actions) ao lado de Estável/Teste.
- [x] CI verde (run #121), teste do Andrey, conferência de todos os
      .md e publicação por ele.

## Bloco v2.6.0 (publicada)
- [x] Iniciar com o Windows/Linux (opt-in), SignPath (preparação),
      acessibilidade leitor de tela, imprimir relatório/checklist, soak.
- [x] Canal dev do self-update, histórico de reuniões por perfil,
      exportar/importar perfil, bump tray-icon/tao/wry (glib advisory
      fora do lock).
- [x] Remote 1:1 com o painel (cenas Capa/Parte/Ocultar, mini-prévia
      no ar, dock de uma mão, desfazer, fila de toques) e apresentação
      sem estado mentiroso (erro não para vídeo, patch-only no painel).

## Bloco v2.5.0 (publicado em 2026-12-16)
- [x] Perfis de congregação (2+ no mesmo PC, migração do cadastro
      atual, circuito/assembleia A/B, troca com gate se reunião ao vivo).
- [x] Calendários: visita do viajante, congresso (3 dias) e assembleia.
- [x] Modo escuro corrigido na raiz; X único nas buscas.
- [x] Remote/app como painel mobile, tema por aparelho (independente
      do PC), animações compartilhadas, testado em viewports de
      celular/tablet claro/escuro.
- [x] Guia, checklist e relatório pós-reunião.
- [x] Distribuição sem custo (Camada 5): download PT/EN, instalador
      NSIS sem admin, .deb, AppImage e checksums.

## Camada 6 — Plataformas
- [x] Android nativo retomado e entregue em blocos (apps/android-native,
      Kotlin/Compose sem WebView): paridade com o painel, checklist,
      notificação do timer, biometria opt-in, tablet master-detail,
      onboarding/termos, circuito automático, relatório em PDF,
      self-update por canal, histórico e ritmo (bloco 38), busca
      rápida/só-temporizador/atalhos (39), widget da tela inicial e
      botões de volume (40), prévia aproximada do overlay (41),
      idioma protegido em toda folha/diálogo, cabeçalho padrão de
      folha e pull-to-refresh em Partes/Mídias (42). Strings PT/EN
      1100/1100. Falta só o que depende de aparelho/PC do
      Andrey (prova em reunião real) e a keystore definitiva dele
      (APK atual sai debug-signed, sem secrets).
- [~] Janela desktop nativa em Rust sem WebView (`docs/APP-RUST-PLAN.md`):
      Fases 1a/1b feitas atrás de flag (`--supervisor`/`--native`,
      feature `native`), com paridade total do /app web na janela
      (4 abas, 2026-12-19), v2.8.0 em desenvolvimento (bump feito, sem publicar); falta prova
      no Windows (bandeja/NVDA/update com supervisor) e o controle de
      reunião nativo (Fases 2–4).
      Remote nativo sem WebKit (APK Android) já é o app entregue
      (ver item acima); o desenho original segue no mesmo doc.
- Escopo fechado (Andrey, 2026-12-19): só Windows, Linux e APK Android;
  iOS fora por enquanto.

## Revisão externa do Claude (2026-12-19) — adiados

Análise item a item em `docs/CLAUDE-REVIEW-ANALYSIS.md` (válida / já
existe / adiada / recusada, filtrada por custo zero, paleta, sem reescrita
ampla e escopo Windows/Linux/APK). Sem versão 2.7.1: a estabilização entra
no bloco pré-2.8.

- [x] Bloco pré-2.8 (válidas P1/P2): SEC-01 CSRF nas rotas de operação;
      ENG-02/03 + NET-01/02/03 persistência coalescida, tick sem clone e
      telemetria por âncora (+ teste de orçamento de rede); SEC-02/03
      limite de corpo por rota e `/cache` só mídia; A11Y-01 + pacote pair;
      docs verdadeiras (PWA/SECURITY), `PRIVACY.md`, checklist de release;
      miudezas SEC-04 (parcial)/06a/b/c/h/10, FE-05/07/08/09, A11Y-02–06.
      Feito localmente em 2026-12-19, sem push (aguardando Andrey).
- [ ] Adiado 2.8: configurar OBS automaticamente (PROD-01) + dono do áudio
      explícito; pareamento com aprovação no PC e código digitável
      (sessão deslizante com aviso de expiração entregue no bloco 36); automação visível/cancelável; fontes Noto
      locais (OFL); CI com e2e/visual/soak e release via CI com
      attestations (workflows colados pelo Andrey); axe no CI; overlay
      resiliente e PC acordado durante a reunião; quem agiu/auditoria;
      `state.json.bak` + recuperar; erros tipados; papéis finos e modos
      Operar/Preparar só com decisão do Andrey.
- [ ] Adiado 3.0 (fundação/contrato): estado tipado + migrações
      versionadas; bundle ES modules/esbuild e CSP estrita; API v1 com
      envelope idempotente, comandos tipados, jobs e OpenAPI; HTTPS na
      LAN/PWA real/Wake Lock web; assinatura offline do update; idiomas
      além de PT/EN/RTL.
- Recusado: modo ensaio acelerado como produto (ensaio removido da UI),
  temas por congregação (paleta), porta alternativa automática, OSC/MIDI.

## Não fazer (decisões)
- Não reescrever o frontend web em Rust/React; a janela desktop nativa
  gradual (APP-RUST-PLAN) é subconjunto ao lado do web, não substituto.
- Não virar serviço em nuvem; local-first, sem conta, sem telemetria.
- Não adicionar configuração sem necessidade operacional real.
