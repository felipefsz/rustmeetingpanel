# Segurança

## Escopo

O painel foi projetado para uso local e escuta em `127.0.0.1:9387` por padrão,
no backend **Rust oficial** (`main`); o PowerShell v1.1.0 em `legacy/ps1/` é
legado sem manutenção e não recebe correções de segurança. Ele não deve ser
publicado diretamente na internet: não há autenticação para exposição
pública nem TLS próprio.

Existe rede local **opt-in** (`settings.lanEnabled`, desligada por
padrão; ligar/desligar vale ao reiniciar). Com ela ligada, aparelhos remotos
precisam estar pareados por QR code (token de uso único, 5 min; só o hash
SHA-256 é guardado) e têm papel **só ver** (sessão de 30 dias, somente
leitura) ou **operar** (sessão de 12 h, comandos de operação e edição do
conteúdo da reunião pelo celular: lower thirds, biblioteca de mídias sem
upload, cântico inicial do fim de semana e semana carregada). Pareamento,
configurações, uploads de arquivo, atualização automática, desligar o
servidor e o overlay continuam acessíveis só do próprio PC; aparelho
só-ver não edita nada. Hosts remotos precisam ser IP
literal (domínios são rejeitados contra DNS rebinding), POSTs remotos exigem
sinais anti-CSRF (JSON, header próprio e Origin do mesmo host) e não há
headers CORS. Aparelhos pareados podem ser revogados na janela do app.

## Proteções atuais

- Uploads validam extensão, `Content-Type`, assinatura, tamanho e caminhos.
- Importação de imagem/poster por URL (painel e aparelho operar, 1:1; o
  upload de arquivo continua só no PC): somente HTTPS na porta 443 para
  destino **público** — IP privado, loopback, link-local, CGNAT e nomes
  de intranet são recusados. O DNS é resolvido, todas as respostas são
  validadas e os endereços são fixados na conexão (sem rebinding entre
  validar e conectar); redirects são seguidos manualmente (máx. 5) com a
  mesma validação a cada salto, sem downgrade para HTTP nem salto para a
  rede local. Teto de 16 MiB por imagem/poster, assinatura conferida, e a
  importação só acontece se couber na quota do cache
  (`settings.cacheMaxGb`), uma de cada vez.
- Layout do lower third pelo aparelho operar é intencional (1:1 com o
  painel): a ação `layout` de `/api/speaker` grava preferências
  persistentes em `settings` — número de slots (2/4), layout
  (`split`/`manual`), nome longo (`shrink`/`grow`) e posições
  (`left`/`center`/`right`) — sempre validadas por enum no servidor.
  Operar é a permissão de modificar conteúdo/apresentação da reunião;
  configuração do servidor (rede local, iniciar com o sistema,
  atualização, desligar, pareamento, overlay) continua só no PC.
- O importador de playlist trata o arquivo como dados e impede traversal.
- HTML, títulos, URLs, diagnósticos e nomes externos são renderizados como texto.
- O proxy aceita somente hosts oficiais permitidos e não é um proxy arbitrário.
- `.env`, estado, cache e logs ficam fora do controle de versão.
- Conteúdo remoto é validado por idioma, semana, publicação e documento antes
  de substituir estado ou cache.
- CSRF local: mutações só-locais exigem header próprio ou origem local —
  um site aberto no navegador do operador não consegue comandar o painel.
- Aparelho só-ver recebe snapshot reduzido do estado (sem settings, perfis
  alheios, guid da congregação ou diagnósticos) em `/api/state`, SSE e
  `/api/calendar`; revogar o aparelho ou expirar a sessão encerra o stream
  ao vivo em até um ping.
- Iniciar com o sistema é opt-in e desligado por padrão
  (`settings.autostartEnabled`): só o botão na tela do servidor, neste PC
  (rota localhost-only com CSRF), grava a entrada do sistema (Windows:
  valor `MeetingPanel` no `HKCU\...\Run`; Linux:
  `~/.config/autostart/meetingpanel.desktop`). Instalador e restauração de
  backup nunca ligam; se a entrada for removida/desligada fora do programa,
  ele não recria sozinho — mostra a divergência na tela do servidor.
- Descoberta mDNS é opt-in e desligada por padrão; só anuncia o serviço na
  rede local, sem abrir acesso (pareamento continua obrigatório).
- Atualização automática: só releases do GitHub do próprio projeto,
  com digest SHA-256 publicado obrigatório (sem digest, não aplica),
  health-check do binário novo antes da troca e rollback para `.old.exe`.
- obs-websocket (opcional, desligado por padrão): a senha fica fora do
  `state.json` (`storage/runtime/`, permissões restritas ao usuário) e só é
  enviada a host loopback/privado, nunca a host público.
- O crate usa `#![forbid(unsafe_code)]`; dependências são auditadas no CI
  (`cargo audit`/clippy) e o `Cargo.lock` é versionado.

Não coloque tokens, senhas ou chaves em código, `storage/`, `cache/` ou issues
públicas. Não altere instalações locais do JW Library ou do Watchtower Library.

## Reporte

Para vulnerabilidades, não publique detalhes exploráveis em issue pública.
Informe o problema de forma privada ao mantenedor, incluindo versão, passos
de reprodução, impacto e um exemplo mínimo sem dados pessoais. Não envie
segredos nem arquivos proprietários JW. Em caso de dúvida, remova dados
sensíveis antes do envio.
