#!/usr/bin/env bash
# Supervisor headless (Fase 1a): sobe, health, restart, instância única,
# porta ocupada por outro programa e filho sem órfão (kill -9 no pai).
# Uso: bash tests/supervisor-headless.sh [binário]  (padrão: debug)
set -u
cd "$(dirname "$0")/.."
BIN="${1:-target/debug/meetingpanel}"
[ -x "$BIN" ] || { echo "binário não encontrado: $BIN (rode cargo build)"; exit 1; }
ROOT="$(mktemp -d)"
PORT=37087 # pool fixo aprovado (AGENTS.md), nao usar RANDOM
BUSY=44739
export MEETINGPANEL_ROOT="$ROOT" MEETINGPANEL_PORT="$PORT" MEETINGPANEL_NO_BROWSER=1
fail() { echo "FALHOU: $1"; kill -9 "$SUP" 2>/dev/null; exit 1; }
health() { curl -fsS -m 2 "http://127.0.0.1:$PORT/api/health" 2>/dev/null; }

mkfifo "$ROOT/in"
"$BIN" --supervisor < "$ROOT/in" > "$ROOT/sup.log" 2>&1 &
SUP=$!
exec 3>"$ROOT/in"
for _ in $(seq 1 50); do health | grep -q '"appId":"meetingpanel"' && break; sleep 0.2; done
health | grep -q '"appId":"meetingpanel"' || fail "health após subir"
echo "ok: sobe + health"

# Instância única: segundo supervisor sai 0 sem derrubar o primeiro.
"$BIN" --supervisor > "$ROOT/second.log" 2>&1 || fail "segundo supervisor deveria sair 0"
grep -q "já está rodando" "$ROOT/second.log" || fail "segundo supervisor sem aviso"
health >/dev/null || fail "primeiro caiu com o segundo"
echo "ok: instância única"

echo restart >&3
sleep 1
for _ in $(seq 1 50); do health >/dev/null && break; sleep 0.2; done
health | grep -q meetingpanel || fail "health após restart"
grep -q "no ar" "$ROOT/sup.log" || fail "log sem status no ar"
echo "ok: restart gracioso"

# Porta ocupada por outro programa: supervisor novo (outro root) recusa.
# Sem bind de prova no supervisor: quem decide é o filho, que tenta o
# bind por ~10 s antes de sair com código 2 — o estranho precisa
# segurar a porta por mais que isso.
python3 -c "import socket,time; s=socket.socket(); s.bind(('127.0.0.1',$BUSY)); s.listen(1); time.sleep(30)" &
FOREIGN=$!
sleep 0.5
MEETINGPANEL_PORT=$BUSY MEETINGPANEL_ROOT="$ROOT/other" "$BIN" --supervisor > "$ROOT/busy.log" 2>&1
[ $? -ne 0 ] || fail "porta ocupada deveria falhar"
grep -q "ocupada por outro programa" "$ROOT/busy.log" || fail "mensagem de porta ocupada"
kill "$FOREIGN" 2>/dev/null
echo "ok: porta ocupada tratada"

# Sem órfão: matar o pai com -9 fecha o pipe e o filho encerra sozinho.
kill -9 "$SUP"
for _ in $(seq 1 25); do health >/dev/null || break; sleep 0.2; done
health >/dev/null && fail "filho órfão continua respondendo"
echo "ok: filho sem órfão (kill -9 no supervisor)"
exec 3>&-
rm -rf "$ROOT"
echo "supervisor-headless: PASS"
