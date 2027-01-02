<picture><source media="(prefers-color-scheme: dark)" srcset="brand/logo-cor-escuro.svg"><img src="brand/logo-cor.svg" width="72" alt="Meeting Panel"></picture>

# Meeting Panel - Reuniões de Meio de Semana e Fim de Semana

**v2.8.0 em desenvolvimento** (publicada: v2.7.0)

Painel local para anunciar, no OBS Studio, a capa da semana, as partes das reuniões, o relógio, mídia e até quatro pessoas. O conteúdo oficial pode ser carregado em português ou inglês.

> **Estado atual:** v2.7.0 publicada; código em **v2.8.0 (em desenvolvimento, ainda não publicada)** — backend **Rust oficial** (Cargo na raiz, `meetingpanel.exe` único) e remote Android nativo Kotlin/Compose (`/remote` web só como reserva). PowerShell v1.1.0 arquivado em `legacy/ps1/` e como pacote baixável nas Releases. Testes Rust: 323 testes listados em 2027-01-02 (`cargo test --locked --offline -- --list`: 317 unitários + 6 de integração; não rodados localmente porque testes de socket abrem porta efêmera fora do pool aprovado — último verde completo: 321 em 2026-12-26, 315+6; verde atual é o do CI); CI: run 229 é a do bloco 42 (só baixar com verde conferido).

## Como iniciar

1. Baixe da release mais recente no GitHub: `meetingpanel.exe` no Windows e `meetingpanel` no Linux (instalador NSIS sem admin, AppImage, pacote `.deb` e `SHA256SUMS` são pacotes opcionais, quando anexados à release). Se houver checksum publicado junto da release, confira o SHA-256. No Windows, o aviso do SmartScreen pode aparecer nas primeiras execuções — ele não some grátis de imediato (só com reputação/assinatura paga; ver `docs/DISTRIBUTION.md`); use "Mais informações > Executar assim mesmo" se o checksum conferir. Ao executar, abre a janela do app e fica na bandeja; o painel abre em http://127.0.0.1:9387/panel (URLs limpas `/panel`, `/overlay`, `/app`, `/remote`, `/guide`; o `.html` antigo continua aceito).
2. No OBS, adicione uma fonte Navegador com a URL http://127.0.0.1:9387/overlay.
3. Defina 1920 x 1080. Para o perfil Leve use 30 FPS; o perfil Completo pode usar 60 FPS em um PC confortável.
4. Mantenha o CSS personalizado vazio e não marque Arquivo local.
5. Para operar dentro do OBS, abra Exibir > Docks > Docks de navegador personalizados e crie um dock com http://127.0.0.1:9387/panel.
6. Use a engrenagem para abrir as categorias Congregação, Geral, Operação, Tela inicial, Saída OBS, Mídia e fontes, Atalhos e Backup e restaurar. Na primeira abertura (2.8.0), o programa pede a congregação e o aceite dos termos/licenças — uma vez só, e de novo apenas se os termos mudarem. As alterações desse menu só são salvas ao clicar em Aplicar; Cancelar ou fechar descarta o rascunho.

Por padrão o painel e a fonte funcionam no mesmo PC, só em loopback (`127.0.0.1:9387`); nenhuma outra máquina acessa a porta. No app Rust, a rede local é **opt-in** (desligada por padrão; ligar/desligar vale ao reiniciar o servidor): com ela ligada, um celular pareado por QR code pode ver ou operar pelo controle remoto — ver "App Rust" abaixo. Nunca exponha a porta diretamente na internet.

## App Rust (oficial)

1. Execute `meetingpanel.exe`. Ele abre a janela nativa do servidor (Slint, sem WebView: status, semana ativa, QR de pareamento, aparelhos pareados, atualização com progresso e OBS) e fica na bandeja do sistema; a janela web antiga segue como reserva (`--webview`) e `--server` roda só o servidor. O painel e o overlay abrem no navegador do operador, nas mesmas URLs de sempre. (Janela nativa padrão: 2.8.0, ainda não publicada; na 2.7.0 baixável a janela é a web.)
2. Painel, overlay e remoto sincronizam por SSE (`GET /api/events`), com polling de `/api/state` apenas como fallback.
3. **Rede local + QR:** ligue a rede local na janela do app, gere o QR escolhendo o papel do aparelho (**só ver**, sessão de 30 dias, ou **operar**, sessão de 12 h) e leia com o celular. O token do QR é de uso único e expira em 5 minutos; aparelhos podem ser revogados na janela do app. Quem opera pode ajustar no celular só as chaves ao vivo liberadas (capa, QR, ritmo etc.); LAN/OBS/autostart/cache/reset, perfis (criar/editar/excluir), uploads, backup, atualização do servidor, desligar o servidor e o overlay continuam só do próprio PC. A sessão de operar renova com o uso (janela ociosa de 12 h, teto de 30 dias do pareamento) e o app avisa antes de expirar.
4. **Controle pelo celular (2.8.0, ainda não publicada):** o caminho principal é o **APK Android nativo** (Kotlin/Compose, sem WebView), pareado pelo QR; ele se atualiza pelos canais Estável/Teste/Alpha com SHA-256 e animação de instalação. Hoje o APK que circula é o **Alpha de teste assinado com chave de teste (debug-signed)** — o Android pode mostrar aviso ao instalar fora da loja, e quando a chave definitiva entrar, trocar de assinatura exige reinstalar uma vez. A página `/remote` (pareamento em `/pair`) segue como reserva no navegador: na rede local HTTP ela funciona como página pareada, **sem instalação como PWA** (manifest/service worker só em contexto seguro) e sem cache offline.
5. **OBS (opcional, desligado por padrão):** com o obs-websocket v5 ligado no OBS, o app troca a cena do programa conforme capa/parte/oculto (nomes de cena configuráveis). A senha do OBS fica fora do `state.json` e só é enviada a host local/privado.
6. **Atualização automática:** a janela do app consulta as releases do GitHub e, ao aplicar, exige o digest SHA-256 publicado, testa o binário novo numa porta descartável, mantém o antigo como `.old.exe` para rollback e reinicia sozinho. Depois que a versão nova abre e serve, o `.old.exe` é removido automaticamente (limpeza no boot seguinte, no máximo).

## Perfis, calendário e operação

- **Perfis de congregação:** 2 ou mais congregações no mesmo PC, com tela de escolha estilo Netflix, troca pelo cabeçalho e circuito com grupo A/B; o cadastro atual migra sozinho para o primeiro perfil e trocar com reunião ao vivo pede confirmação.
- **Calendários:** visita do viajante, congresso (3 dias) e assembleia no mesmo seletor de calendário da semana, com selo do evento mais próximo (inclui Celebração).
- **Guia rápido:** `/guide` embutido no exe (offline, PT/EN), ligado do cabeçalho do painel e da página de download.
- **Fluxo guiado (desde a 2.7.0):** temporizador inicial de 5 min (configurável, auto no horário do hub/manual) → capa ↔ texto do ano em loop (configurável, fundo branco, sem logo) → cântico → comentários iniciais automáticos; finais só após o estudo, comentários na conta do ritmo.
- **Áudio único:** painel só soa sem overlay; overlay aberto assume na mesma minutagem (um dono eleito, sem duplicar).
- **Selecionar ≠ atualizar:** setas/menu só selecionam com algo no ar; Exibir vira Atualizar em mídia, parte e lower thirds. Remote com fluxo guiado, long-press e linha do tempo.
- **Checklist pré-reunião:** verificação pontual (semana, cache, fontes, mídias, oradores, servidor, OBS) com resumo honesto do que não dá para verificar.
- **Relatório pós-reunião:** planejado × real × estouro por parte, em PT/EN, com histórico por perfil; no PC imprime/exporta e no APK (2.8.0) tem o mesmo layout em folha, com compartilhar/salvar em PDF e imprimir (copiar continua texto).
- **Descoberta na rede local (mDNS):** opt-in, desligada por padrão; ajuda o celular a achar o PC sem digitar IP.
- **Idiomas:** interface completa em português e inglês (painel, remote, app, pareamento, guia e erros), além do idioma do conteúdo oficial.

## Vídeos

O painel suporta reprodução de vídeos das reuniões (cânticos e partes com vídeo). O player aparece como barra inferior no painel e pode ser expandido para tela cheia.

- Qualidade padrão: 720p (configurável: 1080p, 720p, 480p, 360p, 240p; vale como teto dos próximos downloads)
- Vídeos são carregados automaticamente quando disponíveis
- Suporte a importação de playlists do JW Library (.jwlplaylist)
- Plyr é o player padrão no painel e no overlay; o player nativo pode ser escolhido separadamente em Gráficos.

### Reunião de fim de semana

O sistema detecta automaticamente sábados e domingos e carrega a programação da Sentinela. O discurso público pode ser configurado manualmente no painel.

## Uso no dia da reunião

1. Confira o quadro de atualizações: ele diferencia dados oficiais online, cópia local, última sincronização, última alteração do operador e última gravação local.
2. Clique em Atualizar agora enquanto o computador estiver conectado. Isso busca o programa no WOL e deixa as imagens oficiais guardadas no cache local.
3. Em Escolher semana, use Número da semana ou Calendário. Uma data é convertida automaticamente para a semana ISO correspondente; a troca automática continua acontecendo na segunda-feira.
4. Use Capa para a composição 16:9 com a capa oficial, período e leitura bíblica.
5. Escolha uma parte e use Parte ou Exibir no OBS dentro do bloco Programa. A chave do cabeçalho do Programa controla a mesma saída. Partes com ilustração oferecem Imagem oficial, estudos bíblicos oferecem Detalhes do estudo e partes com referência oferecem QR: as três chaves são independentes. Assim, é possível exibir somente o título, título com QR, estudo detalhado, foto, ou qualquer combinação que caiba na tela. Clicar novamente no botão ativo oculta a apresentação.
6. Em Slots no painel, escolha 2 para uma operação compacta ou expanda para 4. Preencha um slot e use Exibir; cada lower third so aparece por esse comando e mais de um pode ficar no ar ao mesmo tempo. A chave do cabeçalho remove ou publica a seleção conjunta. Ao exibir uma LT, capa, parte ou relogio saem da tela.
7. Em Distribuição, mantenha Dividir espaço automaticamente para ocupar a largura em colunas, ou use Posições manuais e escolha esquerda, centro ou direita. Em Nomes longos, escolha reduzir a fonte ou aumentar a altura do cartao.
8. Use Ocultar quando não houver texto na tela. O comando remove a apresentação e todas as lower thirds ativas.

O relógio tem três modos: Temporizador (conta para trás), Cronômetro (conta para cima) e Hora atual. A duração aceita minutos, `mm:ss` ou `hh:mm:ss`; os atalhos `-10`, `-5`, `-2`, `+2`, `+5` e `+10 min` ajustam o temporizador ou cronômetro sem permitir tempo negativo. No modo Hora atual, os campos e atalhos de duração desaparecem. A chave no cabeçalho do cartão e o botão Exibir no OBS controlam a mesma saída. O temporizador começa em 5:00 e, quando chega a 0:00, aguarda o atraso configurado em Geral antes de exibir a capa automaticamente.

No bloco Programa, use Adicionar, Editar ou Apagar. Arraste `⋮⋮` para reorganizar o dock; o cartão acompanha o ponteiro e um marcador reserva o destino. O controle `↔` percorre as larguras de `1` até o máximo da grade e então volta para `1`. Em Grade e painel, escolha de 2 a 6 divisões invisíveis, a largura e a altura mínima de cada cartão. A altura automática mede apenas o conteúdo real, ignorando o espaço reservado por reorganizações anteriores; uma altura mínima maior apenas reserva espaço e nunca corta informação. O painel reduz automaticamente a quantidade efetiva de colunas quando a janela não comporta cartões legíveis.

As teclas no painel ajudam durante a operação: C alterna a capa, P alterna a parte, as setas navegam pelas partes, Espaço inicia ou pausa o relógio e Esc oculta. Atalhos não são executados enquanto um campo ou modal está ativo, e uma tecla não pode ser atribuída a dois comandos. O indicador vermelho mostra que há capa, parte, relógio ou LT no ar; nas configurações ele pode ser símbolo, VIVO ou LIVE e ocupar qualquer canto.

O cartão Apresentação preserva o preview completo da cena no ar em qualquer largura de grade. Quando esse cartão sai da área visível, uma faixa compacta com ponto vermelho permanece no topo e leva de volta ao controle correto. Os avisos flutuantes são limitados a cinco. O ícone de histórico no cabeçalho conserva até cem ações com data, hora, minuto e segundo durante a sessão atual do servidor.

## Operação assistida

Na faixa de operação, `Próxima deixa` segue a ordem editorial sem voltar ao
primeiro item. Em `Configurações > Operação`, escolha se a ação apenas prepara
(`preview`) ou também coloca a próxima parte no ar (`air`); o padrão é preparar.
`Ctrl+K` abre a busca local, que encontra partes, cânticos, mídias, pessoas,
QR, configurações e comandos sem enviar o texto para a rede.

O checklist pré-reunião e o `Multiview` mostram imagens e metadados de `Prévia` e `Programa`, sem duplicar
players. A linha do tempo só calcula adiantamento ou atraso depois de
`Iniciar linha do tempo`, usando durações conhecidas. O `Checklist` verifica a
semana, cache, fontes, mídias, oradores e servidor; o estado do OBS aparece
como não verificável quando a integração opcional via obs-websocket
(desligada por padrão, só no app Rust) não está ativa.

Gestos são opcionais e começam desativados: arrastar a seleção para a direita
anuncia, para a esquerda oculta e toque longo acrescenta um minuto ao timer.
Eles ignoram campos, botões e arrastos curtos. Marcadores de áudio só aparecem
quando são fornecidos por metadados reais.

## Perfis visuais

Completo é o padrão visual inicial. Os perfis Leve, Normal e Completo ajustam automaticamente animações, fontes online e frequência de atualização (no app Rust a sincronização é por SSE, com polling só como fallback); ao alterar qualquer item individual, o perfil passa para Personalizado, como em um menu de jogo. O modo Leve usa apenas os recursos locais, remove animações e consulta o servidor com menor frequência.

Em Configurações > Códigos QR é possível ativar ou ocultar o cartão opcional, permitir ou esconder a chave de QR nas partes compatíveis, escolher todas as referências ou somente algumas e selecionar uma apresentação simples ou detalhada. A seção Mídia por parte reúne menus para imagem, detalhes do estudo e QR de cada parte compatível. O painel reconhece referências da leitura bíblica e capítulos de `wcg`, exibe o nome completo da publicação e também aceita qualquer título e link personalizado. O QR é gerado localmente, portanto a exibição no OBS não depende de um serviço externo; apenas o aparelho que lê o código precisa acessar o link.

No cartão Lower thirds, os botões `LT 1` a `LT 4` permitem selecionar várias pessoas e `Exibir selecionadas` coloca todas no ar simultaneamente. Os botões `Exibir` de cada slot continuam funcionando individualmente.

Completo usa as fontes web públicas Noto Sans e Noto Serif entregues pelo próprio JW.ORG e ativa transições curtas por GPU. Ele não usa jQuery, plugins nem fontes de terceiros: JavaScript nativo mantém o painel menor, mais rápido e mais fácil de manter. Se a internet falhar, o navegador usa automaticamente as fontes do sistema. As opções Fonte do painel e Fonte da tela OBS são independentes, com cinco tamanhos cada (o antigo “grande” da tela OBS virou o “normal” padrão, presets deslocados mantendo os tamanhos).

O tema Escuro altera o painel de operação; no remote e no app o tema é por aparelho (claro/escuro independente do PC). O botão ao lado da engrenagem alterna Claro/Escuro imediatamente; dentro das configurações a mudança aguarda Aplicar. Redefinir Atalhos restaura somente as teclas; Redefinir Ordem e grade restaura a disposição; Todas as configurações restaura aparência, cache, layout de lower thirds e perfil, sem apagar o programa ou os nomes.

## Visual

As telas seguem a organização editorial da apostila: fundo claro, margens amplas, cabeçalho de seção com traço fino e as cores do PDF. A paleta é extraída de regiões estáveis da capa: tinta do título, traço/divisor, texto auxiliar e período inferior. Essas quatro funções alimentam a capa, os títulos, os nomes de LT, as linhas e os detalhes do painel sem deixar a ilustração contaminar as cores.

A capa e o relógio são cenas 16:9 opacas, dimensionadas para uma fonte Browser de 1920 x 1080. As lower thirds entram suavemente na parte inferior, sem o texto “Agora”: a linha fica entre o nome e a descrição. O limite de quatro slots evita poluição visual em uma tela grande.

As ilustrações de partes são obtidas do WOL em 1200 x 675 e são exibidas em uma moldura 16:9, sem barras cinzas acima ou abaixo. Quando a descrição é muito extensa, o painel prioriza a leitura: aumenta a área de texto, reduz a tipografia dentro de limites seguros e, somente se necessário, recolhe a imagem em vez de cortar o conteúdo.

A tipografia exata da capa fica incorporada ao PDF oficial e não é extraída nem redistribuída pelo painel. O perfil Completo usa as fontes públicas oficiais do site como alternativa visual natural.

## Atualização semanal

O programa calcula a semana ISO no horário do próprio computador. Ele verifica a cada cinco minutos e, ao chegar uma segunda-feira, passa para a nova semana automaticamente. O botão de atualização também permite informar ano e número da semana para testar uma semana específica.

Os dados vêm da página semanal do WOL. A capa sem marca é extraída uma única vez do JWPUB oficial oferecido pela página das apostilas e fica no cache local para não depender da internet durante a exibição. A paleta separa a tinta do título, o traço/divisor, o texto auxiliar e o período inferior; títulos, linhas, lower thirds e detalhes acompanham a apostila correta sem coletar cores da ilustração.

O catálogo bibliográfico WOL é uma fonte complementar de metadados. Ele atualiza abreviaturas atuais e históricas por idioma em segundo plano, para reconhecer publicações, edições, capítulos, histórias, artigos e páginas. A programação semanal, os documentos da semana e alterações manuais continuam sendo a autoridade; o catálogo nunca substitui uma URL, título ou mídia oficial já validada.

O cache é organizado em `cache/weeks/week-AAAA-SS/<idioma>/<midweek|weekend>/`, com dados e imagens validados para uma língua e tipo de reunião, e `cache/shared/runtime/`, `cache/shared/covers/` e `cache/shared/wol-catalog/`, com recursos reutilizados. O padrão conserva três semanas e permite escolher de 3 a 52. Ao remover semanas excedentes, a limpeza também apaga capas que deixaram de ser referenciadas e arquivos temporários antigos. `jw-icons-all-ad2eb6a.woff` permanece no runtime porque fornece os símbolos oficiais offline.

## Convenção de nomes

Identificadores internos, nomes de arquivos e pastas ficam em inglês. Os textos apresentados ao operador são localizados em português e inglês completos (`src/web/i18n/`). As rotas e códigos de idioma da fonte ficam centralizados em `config/source-languages.json`, preparando o projeto para outros idiomas sem duplicar URLs pelo servidor.

## Versões

A versão pública atual é `2.7.0`; o código está em `2.8.0` (em desenvolvimento, ainda não publicada — é a próxima, sem pular número). As versões públicas seguem o formato `x.y.z` (semver). O número inteiro `version` em `storage/state.json` é uma migração interna do formato dos dados e pode mudar independentemente.

As versões são publicadas nas Releases do GitHub (Windows e Linux juntos):
`meetingpanel.exe` + binário Linux; instalador NSIS sem admin, AppImage,
`.deb` e checksums SHA-256 como pacotes opcionais, quando anexados. Para atualizar, use a atualização automática da janela do app ou
baixe a release nova e substitua o executável; dados em `cache/`/`storage/`
são preservados. São três canais de atualização em Configurações → Geral →
Atualização do programa: **Estável (recomendado)**, **Teste (dev)**
(pre-releases) e **Alpha (Actions/main)** (build mais novo do código,
pode quebrar) — os dois de teste desligados por padrão, com backup
antes da primeira versão não-estável e volta ao estável sempre
oferecida.

Ao terminar uma reunião, o relatório fica no histórico do perfil da
congregação (botão "Histórico de reuniões" na linha do tempo e
aba Mais do APK; no celular é só leitura — só-ver vê a congregação
ativa, quem opera vê todas — e excluir/limpar continua só no PC). Perfis podem ser exportados/importados em arquivo
pelo seletor de congregações, sem senhas nem sessões.

Na v2.6.0 (publicada): iniciar com o sistema opcional e
desligado por padrão (Servidor → Iniciar com o sistema; Windows só
na bandeja, Linux como servidor em segundo plano), anúncios para
leitor de tela sem tagarelar (ritmo, no ar, buscas, diálogos
nomeados) e imprimir/exportar relatório e checklist (A4 sempre
clara ou arquivo .txt).


## Imagem do Estudo Bíblico

Para a parte do Estudo Bíblico, o sistema tenta obter uma imagem em ordem de preferência:

1. **Imagem do capítulo** — ilustração official do WOL (figuras `/wol/mp/`).
2. **Capa do livro** — extraída do JWPUB via API JW CDN, usando mapeamento de título → pub code.
3. **CDN de capas** — padrões `cms-imgp.jw-cdn.org` ou `assetsnffrgf-a.akamaihd.net`.
4. **og:image** — meta tag da página do artigo ou da publicação.
5. **Logo JW** — fallback final para nunca mostrar ícone quebrado.

Capas de publicação ficam em `cache/shared/covers/`; imagens editoriais ficam no cache semanal do idioma e não são reutilizadas entre línguas.

## Atualização da aplicação

No app Rust há atualização automática pelo GitHub em três canais
(Estável = release mais recente; Teste = pre-releases `vX.Y.Z-dev.N`;
Alpha = artefato da run verde mais nova da `main` via nightly.link),
sempre com digest SHA-256 da API do GitHub obrigatório (sem digest,
recusa), health-check do binário novo e rollback para `.old.exe`.
Verificação e aplicação pela janela do app ou pelas Configurações;
detalhes em `docs/DISTRIBUTION.md`. O endpoint `/api/refresh` atualiza apenas os dados da reunião selecionada.

## Estrutura

- `src/*.rs`: backend Rust oficial, um módulo por domínio (`profiles.rs`, `calendar.rs`, `mdns.rs`, `static_assets.rs`, `preflight.rs` etc.); `Cargo.toml`/`Cargo.lock` na raiz. URLs limpas `/panel`, `/overlay`, `/app`, `/remote`, `/guide`.
- `src/web/mobile-kit.js`/`mobile-kit.css`: kit compartilhado remote/app (bottom nav, top menu, tema por aparelho); `docs/guide.html`: guia rápido embutido em `/guide`.
- `legacy/ps1/`: PowerShell v1.1.0 arquivado, sem manutenção.
- `apps/android-native/`: APK Android nativo Kotlin/Compose (controle pelo celular); `apps/android/`: scaffold Tauri guardado.
- `brand/`: logo e identidade visual.
- `PRIVACY.md` e `docs/TERMS.md`: privacidade e termos de uso (PT/EN).
- `src/web/app.html`: janela do app Rust (status, pareamento QR, aparelhos, atualização, OBS). `src/web/remote.html` e `src/web/pair.html`: controle remoto e pareamento do celular; `src/web/manifest.webmanifest` e `src/web/sw.js`: PWA (shell apenas).
- `src/web/vendor/qrcode/`: gerador de QR local `qrcode-generator`, distribuído sob licença MIT.
- `src/web/vendor/plyr/`: player offline Plyr, distribuído sob licença MIT.
- `THIRD-PARTY-NOTICES.md`: avisos e textos de licença das dependências distribuídas.
- `config/source-languages.json`: perfis centrais de idioma, caminhos atuais e legados WOL/JW, semântica, localidade, catálogo bibliográfico e aliases de mídia.
- `src/web/project-notice.txt`: texto único do rodapé do painel.
- `src/web/panel.html`: dock de controle do OBS.
- `src/web/overlay.html`: fonte Browser 1920 x 1080 do OBS; fica transparente quando ocultada.
- `src/web/jw-remote.css`: fontes oficiais carregadas somente no perfil Completo.
- `package.json`: comandos reprodutíveis de validação e testes; não é uma dependência de execução do painel.
- `.env.example`: valores opcionais para desenvolvimento futuro; `.env` permanece local e ignorado pelo Git.
- `seed/week-2026-36.json`: contingência offline para a semana de exemplo.
- `docs/TECHNICAL-DOCUMENTATION.md`: contratos de estado, rotas, classes, IDs, variáveis e convenções para auditoria e manutenção.
- `docs/PROJECT.md`: escopo, arquitetura e decisões do projeto.
- `docs/ROADMAP.md`: funcionalidades concluídas e próximos incrementos.
- `docs/UI-KIT.md`: biblioteca de interface pronta para uso (componentes, tokens, estados, movimento) para humanos e agentes.
- `docs/ASTRYX-ADOPTION.md`: mapa do que foi adotado do Astryx e o que ficou de fora.
- `docs/JW-LIBRARY-NOTES.md`: formato de playlist, schema e rotas do JW Library (interoperabilidade).
- `docs/DOMAIN-NOTES.md`: regras de domínio (Celebração, texto do ano, assembleias, visita do viajante).
- `docs/RUST-MIGRATION.md`: histórico da migração do backend para Rust (concluída; Rust oficial na `main`).
- `docs/EXTERNAL-REFERENCES.md`: avaliação de skills/ferramentas externas e regras de adoção.
- `AGENTS.md` e `CLAUDE.md`: orientação para contribuidores e agentes.
- `SECURITY.md` e `LICENSE`: segurança e licença do código original.
- `cache/weeks/week-AAAA-SS/<idioma>/midweek/`: programa de meio de semana e suas mídias (`midweek.json`).
- `cache/weeks/week-AAAA-SS/<idioma>/weekend/`: reunião de fim de semana e suas mídias (`weekend.json`).
- `cache/shared/runtime/`: fontes, logo e arquivos transitórios; `cache/shared/covers/`: capas reutilizáveis.
- `cache/external/week-AAAA-SS/<idioma>/<midweek|weekend>/<playlist>/`: mídias manuais e playlists importadas, organizadas por semana, idioma e tipo.
- `storage/state.json`: estado de execução (criado automaticamente, não é código-fonte).


## Integração e automação

O servidor local possui endpoints simples para automações, incluindo Stream Tools ou outro controlador HTTP no mesmo PC. No app Rust somam-se o stream SSE `GET /api/events` (estado em tempo real, com polling como fallback), o pareamento de aparelhos da rede local e as rotas de verificação/aplicação da atualização automática; rotas administrativas (configurações, uploads, atualização, desligar) são só do próprio PC. Eles aceitam POST com JSON e retornam o estado atualizado:

- `http://127.0.0.1:9387/api/action` com `{ "action": "cover" }`, `{ "action": "part", "partId": "part-1" }`, `{ "action": "speaker-toggle", "index": 0 }` ou `{ "action": "hide" }`.
- `http://127.0.0.1:9387/api/timer` com `{ "action": "start" }`, `{ "action": "pause" }`, `{ "action": "reset" }`, `{ "action": "displayMode", "value": "timer|stopwatch|clock" }`, `{ "action": "setDuration", "value": 300 }`, `{ "action": "adjust", "value": 120 }` ou `{ "action": "autoCover", "value": true }`.
- `http://127.0.0.1:9387/api/speaker` com `{ "action": "toggle", "index": 0 }` alterna um lower third sem sobrescrever os demais e oculta a apresentação principal.
- `http://127.0.0.1:9387/api/program` com `{ "action": "add|update|delete", ... }` mantém o programa local editável.
- `http://127.0.0.1:9387/api/state` para leitura do estado atual.
- `http://127.0.0.1:9387/api/health` para versão, capacidades, idiomas e layout de cache.
- `POST /api/video` recebe comandos como `{ "action": "play", "id": "<id-da-midia>" }` e retorna o estado atualizado. Pausa, retomada, busca e parada usam o `sessionId` da mídia ativa.
- `http://127.0.0.1:9387/api/import-playlist` aceita o caminho local de um arquivo `.jwlplaylist`; `/api/import-playlist/upload` recebe o arquivo escolhido no painel e retorna uma revisão antes de adicionar mídias.
- `http://127.0.0.1:9387/api/shutdown` com POST vazio encerra somente o servidor local (só do próprio PC).

Assim, uma automação pode acionar as telas sem controlar o dock visualmente.

As marcas, publicações, ilustrações, fontes e ícones JW.ORG/WOL pertencem aos seus respectivos titulares. O painel é uma ferramenta local independente e usa somente recursos públicos oficiais solicitados.
