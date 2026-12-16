# Roteiro — Meeting Panel pós-v2.5.0

Atualizado 2026-12-16 (v2.5.0 publicada; v2.6.0 em desenvolvimento). Rust oficial na `main`, PS1 legado em `legacy/ps1/`. Camadas 0–5 fechadas no essencial. Funcional primeiro; Android é luxo pra depois (pausado).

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
- [x] Modo ensaio: portão no servidor, overlay/OBS bloqueados, selo persistente.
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
- [x] CHANGELOG por versão. [x] Canal dev (pre-release) para
      self-update ligado na v2.6.0 (SemVer com sufixo -dev, backup
      antes do primeiro apply; automação por tag é texto pronto em
      docs/DISTRIBUTION.md para colar no workflow).
- [x] Página de download PT+EN (docs/download.html) com botões
      diretos, requisitos e aviso não-oficial; prints reais via
      scripts/screenshots.cjs (assets da release, fora do repo).

## Bloco v2.6.0 (em desenvolvimento)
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

## Camada 6 — Plataformas (luxo, depois)
- [ ] Android nativo: retomar apps/android-native (checklist, notificação,
      Tile, biometria opt-in, tablet) — servidor intacto.
- [ ] Tauri desktop se a janela wry ficar curta.
- [ ] iOS via PWA melhorado (depende de HTTPS LAN).

## Não fazer (decisões)
- Não reescrever UI em Rust/React; frontend web é a vantagem.
- Não virar serviço em nuvem; local-first, sem conta, sem telemetria.
- Não adicionar configuração sem necessidade operacional real.
