# Plano B — reunião ao vivo

O que acontece sozinho quando algo falha no meio da reunião, e o que
fazer na mão. Curto de propósito: é para ler com a reunião andando.

## Servidor caiu / travou

- O overlay **mantém o último quadro por 10 s** (mídia local continua
  tocando). Se o servidor voltar nesse tempo, ninguém percebe.
- Passados 10 s sem servidor, a saída **oculta em silêncio** — nunca
  aparece erro na transmissão — e o áudio local para.
- O overlay reconecta sozinho com espera crescente (1 s → 30 s) e
  polling de reserva; quando o servidor volta, o quadro atual entra
  de novo sem recarregar a fonte no OBS.
- Na mão: reabra o Meeting Panel. Se ele já estiver aberto, a segunda
  abertura só traz a janela/painel para a frente (instância única).
  No modo supervisor/nativo, use **Reiniciar servidor** na janela.

## PC quer dormir / tela desligar

- Com reunião ativa (timeline, temporizador, overlay, vídeo) ou OBS
  conectado, o programa segura o PC acordado (Windows e Linux).
  Fora da reunião, libera sozinho.
- Desligar: Configurações → Operação → "Manter o PC acordado na
  reunião" → Desativado. Se o sistema recusar a proteção, fica o
  aviso no log (`storage/meetingpanel.log`) e vale conferir a energia
  do PC antes da próxima reunião.

## Celular (remote) não abre

Rode o **Checklist pré-reunião** (item "Rede e celular"): ele diz se
a rede local está ligada, se há celular pareado e se algum foi visto
nos últimos 15 min. Abra o remote no celular para testar de verdade.

Se o PC e o celular estão na mesma rede e a página não abre, o
suspeito é **isolamento de clientes** do roteador (AP isolation,
comum em rede de visitante/convidado). Alternativas, da mais rápida:

1. **Hotspot do Windows**: Configurações → Rede e internet → Hotspot
   móvel. Conecte o celular nesse hotspot e pareie de novo pelo QR
   (o endereço muda).
2. **USB**: cabo no celular + compartilhamento de internet por USB
   (tethering). Pareie pelo QR com o endereço novo.
3. **Roteador**: desligue o isolamento de clientes ou use a rede
   principal em vez da de convidados.

## Perdi configurações/perfis

- Backup automático em `storage/backups/` (últimos 7): ao abrir, 1×
  por dia e antes de toda atualização. Sem segredos (senha do OBS e
  pareamentos não entram).
- Restaurar: Configurações → Restaurar, escolhendo o arquivo
  `auto-AAAAmmdd-HHMMSS-*.json` mais recente antes do problema. A
  restauração guarda o estado atual e dá para desfazer.
- Antes de versão de teste (Teste/Alpha) continua existindo também
  `storage/runtime/pre-dev-backup.json`.

## Sem internet

Vale o que já está baixado: capa, mídias locais e a semana em cache
funcionam offline. O checklist marca o que é só-online antes de
começar — baixe a semana com antecedência.

Prova automatizada destes cenários (kill no timer, upstream 500, disco
cheio): `docs/FAULT-INJECTION.md`.
