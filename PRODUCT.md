# Product

<!-- impeccable:product-schema 1 -->

## Platform

web (painel/overlay/remoto reserva) + app Windows/Linux local (janela nativa do servidor e bandeja) + APK Android nativo, backend Rust oficial

## Users

[Inferido do escopo confirmado] Operadores de mídia de congregações que
preparam e controlam reuniões no OBS Studio, normalmente em um computador
Windows durante uma reunião ao vivo.

## Product Purpose

O Meeting Panel - Reuniões organiza o programa da reunião, mídias oficiais e
personalizadas, QR codes, relógio e lower thirds em um painel de operação. A
saída correspondente é exibida no OBS por Browser Source. Sucesso significa
anunciar o conteúdo correto com rapidez, previsibilidade e possibilidade de
recuperação quando a rede falhar.

## Positioning

[Inferido] É uma ferramenta local, orientada à operação, que combina dados
oficiais JW/WOL, cache validado por semana e idioma, biblioteca de mídia e uma
saída OBS sincronizada sem exigir hospedagem pública ou dependência do JW
Library instalado.

## Operating Context

O operador usa `/panel` como dock do OBS ou navegador e `/overlay` como
saída visual (URLs limpas; `.html` antigo ainda aceito). O servidor roda
por padrão em `127.0.0.1:9387` no backend **Rust oficial** (`main`, exe
único com janela do servidor/bandeja; v2.7.0 pública, código 2.8.0 em desenvolvimento); o PowerShell v1.1.0 é legado em `legacy/ps1/`. As
reuniões de meio de semana e fim de semana são selecionáveis; conteúdo oficial
é consultado online e preservado em cache para uso offline. Português e inglês
são interfaces e idiomas de conteúdo prioritários.

## Capabilities and Constraints

O sistema oferece atualização de reuniões, semanas, imagens, vídeos, cânticos,
playlists `.jwlplaylist`, QR, timer, lower thirds, fontes Plyr/native e
catálogo bibliográfico WOL. O frontend é HTML, CSS e JavaScript sem
framework de runtime; o backend Rust oficial traz sincronização por SSE
(polling só como fallback), rede local opt-in com pareamento por QR e
papéis só-ver/operar (operar com renovação deslizante e teto de 30 dias),
APK Android nativo em paridade de operação com o painel (`/remote` web só
como reserva, sem instalação como PWA na LAN HTTP), tema por aparelho,
onboarding com termos/licenças na primeira abertura, perfis de congregação
com circuito automático (donate), calendários de visita/congresso/
assembleia, guia rápido `/guide`, checklist pré-reunião,
relatório pós-reunião (PDF no APK), descoberta mDNS opt-in, integração opcional com o
OBS via obs-websocket (desligada por padrão) e atualização automática pelo
GitHub com digest, rollback e limpeza automática do `.old.exe`.
Distribuição sem custo: exe + Linux + APK Android (hoje Alpha de teste debug-signed, sem keystore definitiva); instalador NSIS sem admin, AppImage,
`.deb` e checksums opcionais, quando anexados (SmartScreen não some grátis). Interface completa em
português e inglês. O servidor
continua local por padrão (LAN só com opt-in explícito), fontes externas
são oficiais e validadas, uploads não executam HTML, e o Watchtower/JW
Library instalado não é dependência de runtime.

## Brand Commitments

O produto é independente e não afiliado à Watch Tower. A interface deve ser
clara para operação, preservar a identidade editorial reconhecida das fontes
JW/WOL e manter textos próprios localizáveis em português e inglês. Conteúdo,
marcas e mídias JW permanecem de seus respectivos titulares.

## Evidence on Hand

As decisões são sustentadas por `README.md`, `docs/PROJECT.md`,
`docs/TECHNICAL-DOCUMENTATION.md`, `docs/RUST-MIGRATION.md` e
`docs/APP-PLAN.md`, os fluxos existentes em `src/` (`src/*.rs` +
`src/web/`), a suíte de regressão em `tests/` e os testes Rust
(`cargo test` na raiz; 323 testes listados em 2027-01-02 (`cargo test --locked --offline -- --list`: 317 unitários + 6 de integração; não rodados localmente porque testes de socket abrem porta efêmera fora do pool aprovado — último verde completo: 321 em 2026-12-26, 315+6; verde atual é o do CI); CI: run 229 é a do bloco 42 (só baixar com verde conferido)). O projeto também possui exemplos reais de reuniões,
playlists, mídia e uso no OBS documentados e testados localmente.

## Product Principles

- A operação correta e recuperável vem antes de efeitos visuais.
- O estado do servidor é a fonte de verdade entre painel e overlay.
- Conteúdo oficial deve manter identidade de semana, idioma e publicação.
- O modo local deve ser seguro, simples e funcional sem internet após o cache.
- Rede local, OBS e atualização automática são opt-in: desligados por padrão e sem servidor externo.
- Melhorias visuais devem preservar leitura, foco, teclado e operação ao vivo.

## Accessibility & Inclusion

O painel deve funcionar em desktop, mobile e resoluções usadas pelo OBS, com
contraste adequado, foco visível, labels e nomes acessíveis, navegação por
teclado, áreas de toque úteis, textos alternativos e suporte a
`prefers-reduced-motion`. O overlay deve permanecer limpo e legível para quem
acompanha a reunião.
