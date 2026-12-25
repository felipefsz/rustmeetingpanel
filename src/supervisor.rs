//! Supervisor (Fase 1a do docs/APP-RUST-PLAN.md): processo pai leve que
//! sobe o servidor como filho do mesmo exe (`--server-child`), espera o
//! health-check com handshake de versão e sabe reiniciar/parar.
//!
//! Só entra com `--supervisor` (headless) ou `--native` (janela Slint,
//! feature `native`). Sem flag, o comportamento atual não muda nada.
//!
//! Desenho:
//! - Instância única: lock de arquivo do SO (`File::try_lock`, std) em
//!   `storage/supervisor.lock`; o SO libera se o pai morrer. Se já há
//!   supervisor, a segunda abertura só mostra o painel e sai.
//! - Filho sem órfão: o filho lê o stdin (pipe do pai) numa thread e
//!   encerra no EOF — se o pai morrer de qualquer jeito, o pipe fecha.
//!   Sem `unsafe` (Job Object/PR_SET_PDEATHSIG exigiriam FFI); o pipe
//!   funciona igual no Windows e no Linux. Prova no Windows: pendente.
//! - Porta ocupada por outro programa: detectada antes de subir o
//!   filho (bind de prova) e também pelo filho saindo com código 2 /
//!   marcador `storage/port-busy.txt`; vira erro claro, sem loop.
//! - Reiniciar: shutdown gracioso via `POST /api/shutdown` (flush do
//!   estado), espera com timeout e só então mata. Crash do filho no
//!   modo headless: relança com backoff, teto de 5 em 60 s.
//! - Self-update/autostart: o filho é o servidor de sempre, então o
//!   update continua rodando nele; ao trocar o exe e relançar, o novo
//!   processo nasce **sem** `--native/--supervisor` e sem herdar o
//!   marcador/pipe do supervisor (`spawn_panel` limpa env/stdin). O
//!   supervisor vê o filho sair mas a porta responder: é handoff
//!   (`Status::HandedOff`) — não relança, não manda shutdown no novo
//!   servidor e o headless encerra deixando ele no ar. Preservar o
//!   modo nativo após update segue aberto (APP-RUST-PLAN.md).
//!   `--autostart` é repassado ao filho e o supervisor não abre
//!   janela/navegador nesse modo (a entrada de autostart do SO, porém,
//!   ainda lança sem `--native/--supervisor`).

use std::io::{Read, Write};
use std::net::SocketAddr;
use std::path::PathBuf;
use std::process::{Child, Command, Stdio};
use std::time::{Duration, Instant};

pub const FLAG_SUPERVISOR: &str = "--supervisor";
pub const FLAG_NATIVE: &str = "--native";
/// Fallback explícito: janela WebView antiga (/app no wry/tao).
pub const FLAG_WEBVIEW: &str = "--webview";
/// Só servidor, sem janela nenhuma (headless/CI/serviço).
pub const FLAG_SERVER: &str = "--server";
pub const FLAG_SERVER_CHILD: &str = "--server-child";
/// Env que o supervisor põe no filho: pula instância-única/bandeja do
/// `main` (quem manda é o pai) e liga a thread de EOF do stdin.
pub const ENV_SUPERVISED: &str = "MEETINGPANEL_SUPERVISED";
/// Segredo supervisor→filho (env na subida, nunca em arquivo/log): o
/// filho expõe só o SHA-256 dele em `/api/health` (`supervisorProof`),
/// e o pai só opera/manda senha/QR para quem apresenta a prova certa.
/// Outro Meeting Panel na porta (mesma versão, handoff, corrida de
/// bind) não conhece o segredo. O relançamento do self-update limpa
/// esta env junto com `ENV_SUPERVISED`.
pub const ENV_SECRET: &str = "MEETINGPANEL_SUPERVISOR_SECRET";

/// Prova pública do segredo (o que vai no health, nunca o segredo).
pub fn proof_of(secret: &str) -> String {
    use sha2::{Digest, Sha256};
    Sha256::digest(secret.as_bytes())
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect()
}

fn new_secret() -> Option<String> {
    let mut bytes = [0u8; 32];
    getrandom::fill(&mut bytes).ok()?;
    Some(bytes.iter().map(|b| format!("{b:02x}")).collect())
}

/// Resultado da checagem de identidade antes de operar o servidor.
#[derive(Debug, PartialEq, Eq)]
pub enum Identity {
    /// Filho nosso vivo e prova certa: pode operar.
    Ours,
    /// Filho morto/ausente: quem responde na porta não é nosso.
    ChildDead,
    /// Respondeu sem a prova certa (outro Meeting Panel/versão).
    Foreign(Option<String>),
    /// Ninguém respondeu ao health.
    NoAnswer,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Status {
    Starting,
    Running {
        version: String,
    },
    Restarting,
    /// Filho saiu mas outro Meeting Panel responde na porta (self-update
    /// relançou o exe novo fora do supervisor): não é nosso para matar
    /// nem relançar por cima.
    HandedOff {
        version: String,
    },
    Stopped,
    Error(String),
}

impl Status {
    pub fn label_pt(&self) -> String {
        match self {
            Status::Starting => "Servidor iniciando…".into(),
            Status::Running { version } => format!("Servidor no ar (v{version})"),
            Status::Restarting => "Reiniciando o servidor…".into(),
            Status::HandedOff { version } => format!(
                "Servidor v{version} no ar fora do supervisor (atualização?); feche e abra o Meeting Panel para voltar ao modo nativo."
            ),
            Status::Stopped => "Servidor parado".into(),
            Status::Error(message) => format!("Erro: {message}"),
        }
    }
}

#[derive(Clone)]
pub struct Config {
    pub exe: PathBuf,
    pub port: u16,
    pub root: PathBuf,
    pub autostart: bool,
    /// Native window is the front door: the child advertises it in
    /// /api/health so a second launch focuses the window.
    pub native: bool,
}

pub struct Supervisor {
    config: Config,
    child: Option<Child>,
    status: Status,
    restarts: u32,
    /// Segredo desta sessão do supervisor (sobrevive a restart do
    /// filho; morre com o pai). `None` só se o CSPRNG falhar — aí a
    /// identidade cai para filho-vivo + versão, nunca para "confia".
    secret: Option<String>,
    // Mantido aberto: é o lock de instância única (libera no drop/morte).
    _lock: std::fs::File,
}

#[derive(Debug)]
pub enum StartError {
    /// Já existe supervisor (ou servidor) — quem chamou só mostra e sai.
    AlreadyRunning,
    Failed(String),
}

fn http(port: u16, request: &str) -> Option<String> {
    // Deadline TOTAL: timeout por read deixava um servidor pingando
    // bytes travar health/shutdown (e o restart) para sempre.
    let deadline = Instant::now() + Duration::from_millis(1200);
    let addr = SocketAddr::from(([127, 0, 0, 1], port));
    let mut stream =
        std::net::TcpStream::connect_timeout(&addr, Duration::from_millis(400)).ok()?;
    let _ = stream.set_write_timeout(Some(Duration::from_millis(400)));
    stream.write_all(request.as_bytes()).ok()?;
    // Teto de leitura: quem responde na porta pode ser outro programa;
    // health/shutdown são respostas pequenas.
    let mut raw = Vec::new();
    let mut chunk = [0u8; 4096];
    loop {
        let left = deadline.saturating_duration_since(Instant::now());
        if left.is_zero() || raw.len() > 64 * 1024 {
            break;
        }
        let _ = stream.set_read_timeout(Some(left));
        match stream.read(&mut chunk) {
            Ok(0) | Err(_) => break,
            Ok(n) => raw.extend_from_slice(&chunk[..n]),
        }
    }
    Some(String::from_utf8_lossy(&raw).into_owned())
}

/// Health com handshake: é o Meeting Panel e na mesma versão do pai.
pub fn health_version(port: u16) -> Option<String> {
    health_identity(port).map(|(version, _proof)| version)
}

/// Health + prova de identidade do filho (ver `ENV_SECRET`).
pub fn health_identity(port: u16) -> Option<(String, Option<String>)> {
    let body = http(port, "GET /api/health HTTP/1.0\r\nHost: 127.0.0.1\r\n\r\n")?;
    let json = body.split("\r\n\r\n").nth(1)?;
    let value: serde_json::Value = serde_json::from_str(json).ok()?;
    if value["appId"] != "meetingpanel" {
        return None;
    }
    let version = value["releaseVersion"].as_str()?.to_string();
    let proof = value["supervisorProof"]
        .as_str()
        .filter(|proof| !proof.is_empty())
        .map(str::to_string);
    Some((version, proof))
}

impl Supervisor {
    pub fn new(config: Config) -> Result<Self, StartError> {
        let storage = config.root.join("storage");
        std::fs::create_dir_all(&storage).map_err(|e| {
            StartError::Failed(format!("Não consegui criar {}: {e}", storage.display()))
        })?;
        let lock_path = storage.join("supervisor.lock");
        let lock = std::fs::OpenOptions::new()
            .create(true)
            .write(true)
            .truncate(false)
            .open(&lock_path)
            .map_err(|e| StartError::Failed(format!("Não consegui abrir o lock: {e}")))?;
        match lock.try_lock() {
            Ok(()) => {}
            Err(std::fs::TryLockError::WouldBlock) => return Err(StartError::AlreadyRunning),
            Err(std::fs::TryLockError::Error(e)) => {
                return Err(StartError::Failed(format!(
                    "Lock de instância única falhou: {e}"
                )))
            }
        }
        Ok(Self {
            config,
            child: None,
            status: Status::Stopped,
            restarts: 0,
            secret: new_secret(),
            _lock: lock,
        })
    }

    pub fn status(&self) -> Status {
        self.status.clone()
    }
    pub fn child_pid(&mut self) -> Option<u32> {
        self.child
            .as_mut()
            .and_then(|child| match child.try_wait() {
                Ok(None) => Some(child.id()),
                _ => None,
            })
    }

    fn proof_ok(&self, proof: &Option<String>) -> bool {
        match (&self.secret, proof) {
            (Some(secret), Some(proof)) => *proof == proof_of(secret),
            // Sem segredo (CSPRNG falhou): identidade é filho vivo +
            // versão, checados por quem chama.
            (None, _) => true,
            (Some(_), None) => false,
        }
    }

    /// Antes de mutar (settings, senha OBS, token QR, shutdown):
    /// filho nosso vivo E prova certa no health. Senha/token nunca
    /// vão para processo alheio que assumiu a porta.
    pub fn identity(&mut self) -> Identity {
        if self.child_pid().is_none() {
            return Identity::ChildDead;
        }
        match health_identity(self.config.port) {
            Some((version, proof))
                if version == env!("CARGO_PKG_VERSION") && self.proof_ok(&proof) =>
            {
                // Reconfere o filho depois do health: ele pode ter
                // morrido (e outro assumido) durante a chamada.
                if self.child_pid().is_some() {
                    Identity::Ours
                } else {
                    Identity::ChildDead
                }
            }
            Some((version, _proof)) => Identity::Foreign(Some(version)),
            None => Identity::NoAnswer,
        }
    }

    pub fn start(&mut self) -> Result<(), String> {
        if self.child_pid().is_some() {
            return Ok(());
        }
        self.child = None; // filho morto já foi colhido pelo try_wait
                           // Sem bind de prova: ele não é autoritativo (TIME_WAIT, LAN em
                           // 0.0.0.0, corrida) e recusava restart válido. Quem decide é o
                           // bind do filho, com retry próprio e saída 2/marcador se a
                           // porta for de outro programa (wait_healthy traduz).
                           // Porta ocupada: distingue "já é o Meeting Panel" de outro programa.
        if let Some(version) = health_version(self.config.port) {
            // Pós-update (bloco 23): servidor novo roda --server fora
            // do supervisor; reabrir o nativo assume: shutdown gracioso
            // dele (mesma versão) e sobe como filho vigiado. Versão
            // diferente = handoff, nunca derruba servidor alheio.
            if version != env!("CARGO_PKG_VERSION") {
                self.status = Status::HandedOff {
                    version: version.clone(),
                };
                return Err(format!(
                    "Servidor v{version} fora do supervisor; feche e abra o Meeting Panel."
                ));
            }
            let _ = http(
                self.config.port,
                "POST /api/shutdown HTTP/1.0\r\nHost: 127.0.0.1\r\nX-MeetingPanel-Action: supervisor\r\nContent-Length: 0\r\n\r\n",
            );
            let deadline = Instant::now() + Duration::from_secs(5);
            while health_version(self.config.port).is_some() && Instant::now() < deadline {
                std::thread::sleep(Duration::from_millis(100));
            }
            if health_version(self.config.port).is_some() {
                let message =
                    "Servidor anterior não encerrou para o modo nativo assumir.".to_string();
                self.status = Status::Error(message.clone());
                return Err(message);
            }
        }
        self.status = Status::Starting;
        let mut command = Command::new(&self.config.exe);
        command
            .arg(FLAG_SERVER_CHILD)
            .env(ENV_SUPERVISED, "1")
            .env(ENV_SECRET, self.secret.clone().unwrap_or_default())
            .env("MEETINGPANEL_PORT", self.config.port.to_string())
            .env("MEETINGPANEL_ROOT", &self.config.root)
            .env(
                crate::instance::ENV_NATIVE_WINDOW,
                if self.config.native { "1" } else { "0" },
            )
            .env("MEETINGPANEL_NO_TRAY", "1")
            .env("MEETINGPANEL_NO_BROWSER", "1")
            .stdin(Stdio::piped())
            .stdout(Stdio::null())
            .stderr(Stdio::null());
        if self.config.autostart {
            command.arg(crate::autostart::FLAG);
        }
        let child = match command.spawn() {
            Ok(child) => child,
            Err(e) => {
                let message = format!("Não consegui subir o servidor: {e}");
                self.status = Status::Error(message.clone());
                return Err(message);
            }
        };
        self.child = Some(child);
        self.wait_healthy(Duration::from_secs(20))
    }

    fn wait_healthy(&mut self, timeout: Duration) -> Result<(), String> {
        let deadline = Instant::now() + timeout;
        loop {
            // Filho morto primeiro: health respondendo depois disso é
            // outro processo (corrida/self-update), nunca o nosso —
            // aceitar seria declarar Running um servidor alheio.
            if let Some(child) = self.child.as_mut() {
                if let Ok(Some(exit)) = child.try_wait() {
                    self.child = None;
                    if let Some(version) = health_version(self.config.port) {
                        self.status = Status::HandedOff {
                            version: version.clone(),
                        };
                        return Err(format!(
                            "Outro Meeting Panel (v{version}) já responde nesta porta; o supervisor não vai relançar nem encerrar ele."
                        ));
                    }
                    let marker = self.config.root.join("storage/port-busy.txt");
                    let message = if exit.code() == Some(2) || marker.exists() {
                        crate::port_busy_message(self.config.port)
                    } else {
                        format!(
                            "O servidor fechou ao iniciar ({exit}); veja storage/meetingpanel.log."
                        )
                    };
                    self.status = Status::Error(message.clone());
                    return Err(message);
                }
            }
            if let Some((version, proof)) = health_identity(self.config.port) {
                if version == env!("CARGO_PKG_VERSION") && self.proof_ok(&proof) {
                    // Confirma que o filho segue vivo: health pode ter
                    // vindo de quem ganhou a corrida pelo bind.
                    if self.child_pid().is_some() {
                        self.status = Status::Running { version };
                        return Ok(());
                    }
                    continue;
                }
                if self.secret.is_none() && version != env!("CARGO_PKG_VERSION") {
                    let message = format!(
                        "Servidor respondeu na versão {version}, mas o supervisor é {}; feche o outro Meeting Panel.",
                        env!("CARGO_PKG_VERSION")
                    );
                    self.kill_child();
                    self.status = Status::Error(message.clone());
                    return Err(message);
                }
                // Respondeu sem a nossa prova: é outro Meeting Panel
                // (corrida de bind/handoff). Não declara Running nem
                // mata o alheio: espera o nosso filho sair (bind
                // falhou → handoff no topo do laço) ou o deadline.
            }
            if Instant::now() >= deadline {
                self.kill_child();
                let message = "O servidor não respondeu ao health-check a tempo; veja storage/meetingpanel.log.".to_string();
                self.status = Status::Error(message.clone());
                return Err(message);
            }
            std::thread::sleep(Duration::from_millis(100));
        }
    }

    fn kill_child(&mut self) {
        if let Some(mut child) = self.child.take() {
            // Fechar o stdin primeiro: o filho encerra sozinho no EOF.
            drop(child.stdin.take());
            let deadline = Instant::now() + Duration::from_secs(3);
            loop {
                match child.try_wait() {
                    Ok(Some(_)) => return,
                    _ if Instant::now() >= deadline => break,
                    _ => std::thread::sleep(Duration::from_millis(50)),
                }
            }
            let _ = child.kill();
            let _ = child.wait();
        }
    }

    /// Parada graciosa: /api/shutdown faz flush do estado; timeout → kill.
    pub fn stop(&mut self) {
        // Só manda shutdown se é o filho nosso (vivo + prova certa):
        // porta respondendo sem a prova é servidor alheio/atualizado.
        if self.identity() == Identity::Ours {
            let _ = http(
                self.config.port,
                "POST /api/shutdown HTTP/1.0\r\nHost: 127.0.0.1\r\nX-MeetingPanel-Action: supervisor\r\nContent-Length: 0\r\n\r\n",
            );
            let deadline = Instant::now() + Duration::from_secs(5);
            while self.child_pid().is_some() && Instant::now() < deadline {
                std::thread::sleep(Duration::from_millis(50));
            }
            self.kill_child();
        } else if self.child_pid().is_some() {
            // Filho vivo mas quem responde não é ele: fecha o pipe
            // (EOF encerra o nosso) sem mandar shutdown no alheio.
            self.kill_child();
        } else {
            self.child = None;
        }
        if !matches!(self.status, Status::HandedOff { .. }) {
            self.status = Status::Stopped;
        }
    }

    pub fn restart(&mut self) -> Result<(), String> {
        if let Status::HandedOff { version } = &self.status {
            return Err(format!(
                "Servidor v{version} está fora do supervisor; feche e abra o Meeting Panel para reiniciar pelo modo nativo."
            ));
        }
        self.status = Status::Restarting;
        self.stop();
        self.restarts += 1;
        self.start()
    }

    /// Filho morreu sozinho? Devolve o status atualizado (sem relançar;
    /// quem decide relançar é o loop headless / a janela).
    pub fn poll(&mut self) -> Status {
        if matches!(self.status, Status::Running { .. }) && self.child_pid().is_none() {
            self.child = None;
            // Porta ainda responde = self-update relançou fora do
            // supervisor (ou outro MP assumiu): handoff, não crash.
            // Relançar por cima e depois encerrar o supervisor mataria
            // o servidor novo (pipe/shutdown) — era o bug do update.
            self.status = match health_version(self.config.port) {
                Some(version) => Status::HandedOff { version },
                None => Status::Error(
                    "O servidor parou inesperadamente; veja storage/meetingpanel.log.".into(),
                ),
            };
        }
        self.status.clone()
    }
}

impl Drop for Supervisor {
    fn drop(&mut self) {
        self.kill_child();
    }
}

/// Thread do filho: EOF no stdin (pai morreu/fechou o pipe) encerra o
/// servidor — é o anti-órfão, sem unsafe e igual nos dois sistemas.
pub fn watch_parent_pipe() {
    std::thread::spawn(|| {
        let mut sink = [0u8; 64];
        let mut stdin = std::io::stdin().lock();
        loop {
            match stdin.read(&mut sink) {
                Ok(0) | Err(_) => {
                    eprintln!("meetingpanel: supervisor encerrou; fechando o servidor.");
                    std::process::exit(0);
                }
                Ok(_) => {}
            }
        }
    });
}

/// Registra uma queda/tentativa e devolve quantas houve na janela de
/// 60 s. Só conta eventos reais (transição p/ Error ou tentativa de
/// relançar que falhou) — contar a cada poll do status Error fazia o
/// supervisor desistir em segundos e, no handoff, derrubar o update.
fn record_crash(crashes: &mut Vec<Instant>, now: Instant) -> usize {
    crashes.retain(|t| now.duration_since(*t) < Duration::from_secs(60));
    crashes.push(now);
    crashes.len()
}

/// Modo headless (`--supervisor`): sobe, vigia e relança com backoff.
/// Comandos no stdin (um por linha): `restart`, `status`, `quit`.
/// EOF no stdin NÃO encerra (autostart roda sem stdin); Ctrl-C/morte do
/// pai fecha o pipe do filho, que encerra junto.
pub fn run_headless(config: Config) -> i32 {
    let port = config.port;
    let autostart = config.autostart;
    let mut supervisor = match Supervisor::new(config) {
        Ok(supervisor) => supervisor,
        Err(StartError::AlreadyRunning) => {
            if !autostart {
                crate::instance::focus_existing(port);
            }
            return 0;
        }
        Err(StartError::Failed(message)) => {
            eprintln!("meetingpanel: {message}");
            return 1;
        }
    };
    if let Err(message) = supervisor.start() {
        eprintln!("meetingpanel: {message}");
        return 1;
    }
    println!(
        "meetingpanel supervisor: {} em http://127.0.0.1:{port}/panel",
        supervisor.status().label_pt()
    );
    println!("comandos: restart | status | quit");

    let (tx, rx) = std::sync::mpsc::channel::<String>();
    std::thread::spawn(move || {
        use std::io::BufRead;
        for line in std::io::stdin().lock().lines() {
            match line {
                Ok(line) => {
                    if tx.send(line.trim().to_string()).is_err() {
                        break;
                    }
                }
                Err(_) => break,
            }
        }
        // EOF: mantém o supervisor vivo (autostart); só `quit`/morte sai.
        std::mem::forget(tx);
    });

    let mut crashes: Vec<Instant> = Vec::new();
    let mut next_retry: Option<Instant> = None;
    loop {
        match rx.recv_timeout(Duration::from_millis(500)) {
            Ok(command) => match command.as_str() {
                "restart" => match supervisor.restart() {
                    Ok(()) => println!(
                        "meetingpanel supervisor: {} (reinícios: {})",
                        supervisor.status().label_pt(),
                        supervisor.restarts
                    ),
                    Err(message) => eprintln!("meetingpanel: {message}"),
                },
                "status" => println!(
                    "meetingpanel supervisor: {}",
                    supervisor.status().label_pt()
                ),
                "quit" | "exit" => {
                    supervisor.stop();
                    return 0;
                }
                "" => {}
                other => eprintln!("meetingpanel: comando desconhecido: {other}"),
            },
            Err(std::sync::mpsc::RecvTimeoutError::Timeout) => match supervisor.poll() {
                Status::HandedOff { .. } => {
                    // Self-update assumiu: sair sem tocar no servidor
                    // novo (ele não herda pipe/env do supervisor).
                    println!(
                        "meetingpanel supervisor: {}",
                        supervisor.status().label_pt()
                    );
                    return 0;
                }
                Status::Error(_) => {
                    let now = Instant::now();
                    match next_retry {
                        None => {
                            let count = record_crash(&mut crashes, now);
                            if count > 5 {
                                eprintln!("meetingpanel: servidor caiu 5 vezes em 60 s; supervisor encerrando.");
                                return 1;
                            }
                            let backoff = Duration::from_millis(500 * count as u64);
                            eprintln!("meetingpanel: servidor caiu; relançando em {backoff:?}…");
                            next_retry = Some(now + backoff);
                        }
                        Some(at) if now >= at => match supervisor.start() {
                            Ok(()) => {
                                next_retry = None;
                                println!(
                                    "meetingpanel supervisor: {}",
                                    supervisor.status().label_pt()
                                );
                            }
                            Err(message) => {
                                eprintln!("meetingpanel: {message}");
                                if matches!(supervisor.status(), Status::HandedOff { .. }) {
                                    return 0;
                                }
                                let count = record_crash(&mut crashes, Instant::now());
                                if count > 5 {
                                    eprintln!("meetingpanel: servidor caiu 5 vezes em 60 s; supervisor encerrando.");
                                    return 1;
                                }
                                next_retry = Some(
                                    Instant::now() + Duration::from_millis(500 * count as u64),
                                );
                            }
                        },
                        Some(_) => {}
                    }
                }
                _ => next_retry = None,
            },
            Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => {
                std::thread::sleep(Duration::from_millis(500));
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn status_labels_pt() {
        assert!(Status::Running {
            version: "2.7.0".into()
        }
        .label_pt()
        .contains("no ar"));
        assert!(Status::Error("x".into()).label_pt().starts_with("Erro:"));
    }

    #[test]
    fn single_instance_lock_blocks_second() {
        let root = std::env::temp_dir().join(format!("mp-sup-lock-{}", std::process::id()));
        let config = Config {
            exe: PathBuf::from("meetingpanel"),
            port: 0,
            root: root.clone(),
            autostart: false,
            native: false,
        };
        let first = Supervisor::new(config.clone()).unwrap();
        assert!(matches!(
            Supervisor::new(config.clone()),
            Err(StartError::AlreadyRunning)
        ));
        drop(first);
        // Lock liberado no drop: o próximo supervisor entra.
        assert!(Supervisor::new(config).is_ok());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn health_version_rejects_foreign_server() {
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        std::thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut buf = [0u8; 512];
                let _ = stream.read(&mut buf);
                let _ = stream.write_all(
                    b"HTTP/1.0 200 OK\r\nContent-Type: application/json\r\n\r\n{\"appId\":\"outro\",\"releaseVersion\":\"9.9.9\"}",
                );
            }
        });
        assert_eq!(health_version(port), None);
    }
    /// Servidor falso que responde health como Meeting Panel e conta
    /// shutdowns: é o "servidor atualizado/alheio" dos testes abaixo.
    fn fake_panel() -> (u16, std::sync::Arc<std::sync::atomic::AtomicUsize>) {
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let shutdowns = std::sync::Arc::new(std::sync::atomic::AtomicUsize::new(0));
        let counter = shutdowns.clone();
        std::thread::spawn(move || {
            for stream in listener.incoming() {
                let Ok(mut stream) = stream else { break };
                let counter = counter.clone();
                std::thread::spawn(move || {
                    let mut buf = [0u8; 1024];
                    let n = stream.read(&mut buf).unwrap_or(0);
                    let request = String::from_utf8_lossy(&buf[..n]);
                    if request.contains("/api/shutdown") {
                        counter.fetch_add(1, std::sync::atomic::Ordering::SeqCst);
                    }
                    let body = format!(
                        "{{\"appId\":\"meetingpanel\",\"releaseVersion\":\"{}\"}}",
                        env!("CARGO_PKG_VERSION")
                    );
                    let _ = stream.write_all(
                        format!("HTTP/1.0 200 OK\r\nContent-Type: application/json\r\n\r\n{body}")
                            .as_bytes(),
                    );
                });
            }
        });
        (port, shutdowns)
    }

    fn dead_child() -> Child {
        #[cfg(windows)]
        let mut command = {
            let mut c = Command::new("cmd");
            c.args(["/C", "exit", "0"]);
            c
        };
        #[cfg(not(windows))]
        let mut command = Command::new("true");
        let mut child = command.spawn().unwrap();
        child.wait().unwrap();
        child
    }

    fn test_supervisor(port: u16, name: &str) -> Supervisor {
        let root = std::env::temp_dir().join(format!("mp-sup-{name}-{}", std::process::id()));
        Supervisor::new(Config {
            exe: PathBuf::from("meetingpanel"),
            port,
            root,
            autostart: false,
            native: false,
        })
        .unwrap()
    }

    #[test]
    fn dead_child_with_health_answering_is_handoff_not_running() {
        // Self-update/corrida: filho morto + health respondendo nunca
        // pode virar Running (servidor alheio) nem Error relançável.
        let (port, shutdowns) = fake_panel();
        let mut supervisor = test_supervisor(port, "handoff");
        supervisor.child = Some(dead_child());
        assert!(supervisor.wait_healthy(Duration::from_secs(2)).is_err());
        assert!(matches!(supervisor.status(), Status::HandedOff { .. }));
        // stop/restart não podem desligar o servidor que assumiu.
        supervisor.stop();
        assert!(supervisor.restart().is_err());
        assert_eq!(shutdowns.load(std::sync::atomic::Ordering::SeqCst), 0);
    }

    #[test]
    fn poll_after_update_is_handoff_not_crash() {
        let (port, _shutdowns) = fake_panel();
        let mut supervisor = test_supervisor(port, "poll");
        supervisor.status = Status::Running {
            version: env!("CARGO_PKG_VERSION").into(),
        };
        supervisor.child = Some(dead_child());
        assert!(matches!(supervisor.poll(), Status::HandedOff { .. }));
    }

    #[test]
    fn trickling_server_hits_total_deadline() {
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        std::thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut buf = [0u8; 512];
                let _ = stream.read(&mut buf);
                for _ in 0..50 {
                    if stream.write_all(b"x").is_err() {
                        break;
                    }
                    std::thread::sleep(Duration::from_millis(80));
                }
            }
        });
        let started = Instant::now();
        assert_eq!(health_version(port), None);
        assert!(
            started.elapsed() < Duration::from_secs(3),
            "deadline total não segurou: {:?}",
            started.elapsed()
        );
    }

    #[test]
    fn proof_is_sha256_of_secret() {
        // Vetor conhecido do SHA-256("abc").
        assert_eq!(
            proof_of("abc"),
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        );
        assert_ne!(new_secret(), new_secret());
    }

    #[test]
    fn identity_rejects_foreign_without_proof() {
        let (port, shutdowns) = fake_panel();
        let mut supervisor = test_supervisor(port, "identity");
        // Sem filho: nunca é nosso, mesmo com health respondendo.
        assert_eq!(supervisor.identity(), Identity::ChildDead);
        // Filho vivo mas health sem a prova: alheio, sem shutdown nele.
        #[cfg(windows)]
        let mut command = {
            let mut c = Command::new("cmd");
            c.args(["/C", "ping -n 6 127.0.0.1 >NUL"]);
            c
        };
        #[cfg(not(windows))]
        let mut command = {
            let mut c = Command::new("sleep");
            c.arg("5");
            c
        };
        supervisor.child = Some(command.spawn().unwrap());
        assert!(matches!(supervisor.identity(), Identity::Foreign(_)));
        supervisor.stop();
        assert_eq!(shutdowns.load(std::sync::atomic::Ordering::SeqCst), 0);
    }

    #[test]
    fn crash_cap_counts_events_not_polls() {
        let mut crashes = Vec::new();
        let now = Instant::now();
        for expected in 1..=6 {
            assert_eq!(record_crash(&mut crashes, now), expected);
        }
        // Fora da janela de 60 s, o contador recomeça.
        let later = now + Duration::from_secs(61);
        assert_eq!(record_crash(&mut crashes, later), 1);
    }
}
