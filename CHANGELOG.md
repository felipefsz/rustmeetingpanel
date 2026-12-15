# Changelog — Meeting Panel

## v2.4.0

- URLs limpas: /panel, /overlay, /app e /remote (o .html antigo continua).
- Atualização tenta de novo quando o Windows bloqueia o exe novo (erro 4551).
- Conferência da congregação salva pelo guid no hub.
- Página de download PT/EN.
- Remoto com mais controle: papel/expiração da sessão, selo de ensaio, ±1 min, cronômetro/QR na TV, mídias e próxima parte nomeada; app no mesmo kit visual do painel.

## v2.3.0
- Modo ensaio: nada vai ao ar (overlay e OBS bloqueados no servidor).
- Descoberta automática na rede local (mDNS), opt-in.
- Pacote Linux .deb via script.
- Liberar espaço do cache agora, nas configurações.
- Log de arranque estruturado; Dependabot semanal.
- Regressão visual do painel e auditoria de acessibilidade nos testes.
- Desfazer restauração de backup pelo aviso; cenas do OBS listadas na configuração.

Versão: SemVer disciplinado (minor ao fechar camada, patch para correções).

## v2.2.0 — Camadas 2–4: domínio, interface, integrações
- Congregação do hub nas configurações, horários oficiais e aviso de mudança.
- Selo único: Celebração, assembleia do circuito, congresso, visita do viajante.
- Texto diário velho marcado como offline; semana automática segura.
- Status único Pronto/Atualizando/Cache/Falhou; alvos ao vivo ≥44px.
- Relatório da reunião copiável; dica de primeira execução.
- API de sessão (papel/expiração); OBS com backoff e status no painel.
- Auditoria de acessibilidade (contraste, zoom 200%, alvos).

## v2.1.0 — Camada 1: confiabilidade (incluída na v2.2.0)
- Playlist em streaming via disco com progresso; quota de cache com medidor.
- Backup/restore com resumo e undo; diagnóstico copiável redigido.
- Teto de conexões SSE; varredura de arquivos temporários no boot.
- CI de frontend e cargo-deny; soak test acelerado.

## v2.0.1
- Token de pareamento e sessão falham fechado sem CSPRNG.
- README oficial Rust.

## v2.0.0
- Corte para Rust: exe único Windows/Linux, janela própria, bandeja.
- LAN opt-in com pareamento QR, controle remoto mobile/PWA.
- obs-websocket opcional; self-update pelo GitHub Releases.

## v1.1.0-ps1 (legado)
- Última versão PowerShell, arquivada em `legacy/ps1/`.
