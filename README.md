# Quest Commander

Painel de controle remoto **ADB over Wi-Fi** para **Meta Quest 3**, desenvolvido em Android nativo com **Kotlin** e **Jetpack Compose**. Permite gerenciar aplicativos, fazer sideload de APKs, explorar arquivos, enviar links para o navegador VR e executar comandos shell diretamente pelo celular — **sem precisar instalar nenhum aplicativo auxiliar no Meta Quest 3**.

---

## Principais Funcionalidades

### 1. Conexão ADB Wireless e Controles Rápidos
- **Barra de Status Persistente**: Exibe em todas as abas se o Meta Quest 3 está conectado via ADB Wi-Fi, nível de bateria, endereço IP/porta e um botão rápido de **Reconectar**.
- **Descoberta Automática na Rede**: Varre a rede Wi-Fi local (ignorando o próprio IP do celular) e detecta portas dinâmicas de Depuração Sem Fio (`30000–60999`) ou a porta padrão `5555`.
- **Ativação da Porta 5555 via USB-C (OTG) sem PC**: Conecte o celular ao Quest 3 por alguns segundos com um cabo USB-C para ativar o modo `adb tcpip 5555` diretamente pelo app.
- **Fixar Porta 5555**: Botão dedicado para travar a escuta ADB na porta `5555` após conectar por uma porta dinâmica.
- **Controle Remoto de Energia**: Desperte a tela do headset remotamente (`KEYCODE_WAKEUP`), reinicie o dispositivo e monitore telemetria em tempo real (modelo, versão do Android, bateria e armazenamento).

### 2. Abrir Links no Navegador do Quest 3
- **Envio Direto para o Meta Quest Browser** (`com.oculus.browser`, com fallback para intent padrão `VIEW`).
- **Colar e Abrir em 1 Toque**: Leia o link da área de transferência do celular e abra imediatamente no headset — disponível tanto no card da aba **Conexão** quanto pelo atalho de globo na barra superior em qualquer tela.
- **Proteção de URL e Despertar Automático**: Adiciona `https://` automaticamente quando omitido, escapa caracteres especiais (`&`, `?`, `=`, `#`) no shell e acorda a tela do Quest 3 antes de abrir a página.

### 3. Sideload de APKs
- Seletor nativo de arquivos `.apk` via `ActivityResultContracts.OpenDocument` (sem permissões amplas de armazenamento).
- Envio assíncrono via protocolo binário nativo **ADB SYNC** (`SEND` / `DATA` / `DONE`) para `/data/local/tmp` com barra de progresso em tempo real.
- Instalação automática via `pm install -r -d -g` e limpeza do arquivo temporário ao concluir.

### 4. Gerenciador de Arquivos VR
- **Barra de Armazenamento Interno**: Mostra espaço usado, livre e total do Meta Quest 3 diretamente no topo da aba.
- Navegação por diretórios do armazenamento interno (`/sdcard`), criação de novas pastas e exclusão de arquivos/diretórios.
- Transferência bidirecional assíncrona (**Push** do celular para o Quest 3 e **Pull** do Quest 3 para o celular) usando **ADB SYNC**.

### 5. Gerenciador de Aplicativos
- Lista aplicativos instalados no Meta Quest 3 com opção de alternar entre apps de usuário e apps de sistema, além de barra de busca.
- Permite **abrir aplicativos** diretamente no headset.
- **Desinstalação em Lote**: Seleção múltipla com checkboxes, contador no ícone da aba e execução sequencial assíncrona de desinstalação com acompanhamento de progresso.

### 6. Terminal ADB Shell
- Console interativo para executar comandos ADB shell diretamente no Meta Quest 3, mantendo histórico de logs de todas as operações realizadas pelo app.

---

## Como Usar

### Pré-requisitos
1. **Modo Desenvolvedor** ativado no Meta Quest 3 (pelo app Meta Horizon no celular).
2. Celular Android (Android 7.0 / API 24 ou superior) e Meta Quest 3 conectados à **mesma rede Wi-Fi**.

### Conectando ao Meta Quest 3
1. **Sem PC (via Cabo USB-C OTG — recomendado)**:
   - Conecte um cabo USB-C entre o celular e o Quest 3.
   - Toque em **Ativar Porta 5555 via Cabo USB (OTG)** na aba **Conexão** e aceite a permissão de depuração no headset.
   - Desconecte o cabo: o app detectará o IP do Quest 3 e conectará via Wi-Fi automaticamente na porta `5555`.
2. **Pela Depuração Sem Fio do Quest 3**:
   - Informe o IP do Quest 3 (ou use o scanner de rede) e toque em **Conectar** ou **Buscar Porta no IP**.
   - Após conectar, use **Fixar Porta 5555 no Quest 3** para facilitar reconexões futuras.
3. **Via PC (opcional)**:
   - Com o Quest 3 conectado ao PC via USB, execute `adb tcpip 5555`, desconecte o cabo e conecte pelo IP no Quest Commander.

> **Dica:** Na primeira conexão, marque **"Sempre permitir a partir deste computador"** no aviso exibido dentro do Meta Quest 3 para evitar novas solicitações de autorização.

---

## Arquitetura e Tecnologias

O projeto segue arquitetura **MVVM / Clean Architecture** com separação clara de responsabilidades:

- **Linguagem**: Kotlin
- **Interface**: Jetpack Compose + Material Design 3 (tema escuro de alto contraste)
- **Concorrência e Estado**: Kotlin Coroutines, `StateFlow` e `collectAsStateWithLifecycle`
- **Protocolo ADB Nativo em Kotlin**: Implementação própria de autenticação RSA 2048-bit, transporte TCP/IP, ativação USB OTG e protocolo binário `ADB SYNC` (sem depender de binários externos)

### Estrutura de Pastas

```text
app/src/main/java/com/example/
├── MainActivity.kt
├── core/adb/
│   ├── AdbKeyManager.kt        # Geração e persistência do par de chaves RSA para autenticação ADB
│   ├── AdbProtocol.kt          # Framing de pacotes ADB (CNXN, AUTH, OPEN, WRTE, OKAY, CLSE)
│   ├── AdbSocketClient.kt      # Cliente TCP/IP assíncrono, shell e protocolo binário ADB SYNC
│   ├── AdbNetworkScanner.kt    # Descoberta de dispositivos na sub-rede e varredura de portas
│   └── UsbAdbActivator.kt      # Ativação de tcpip:5555 via USB-C OTG direto do celular
├── domain/model/
│   ├── AdbConnectionState.kt   # Estados de conexão (Disconnected, Connecting, AwaitingAuth, Connected, Error)
│   ├── QuestDeviceInfo.kt      # Telemetria (modelo, Android, bateria, armazenamento)
│   ├── QuestFileItem.kt        # Modelo de arquivos e pastas do headset
│   ├── QuestPackage.kt         # Modelo de pacotes instalados e estado de seleção
│   └── SideloadTask.kt         # Estado e progresso do sideload de APKs
├── data/repository/
│   ├── QuestRepository.kt      # Contrato das operações ADB
│   └── QuestRepositoryImpl.kt  # Implementação dos comandos ADB, parsers e transferências
└── ui/
    ├── viewmodel/
    │   └── QuestDashboardViewModel.kt
    ├── screens/
    │   ├── MainScreen.kt       # Scaffold, barra de status persistente, navegação e modal de links
    │   ├── ConnectionTab.kt    # Conexão Wi-Fi, scanner, USB OTG, links no navegador e telemetria
    │   ├── PackagesTab.kt      # Lista de apps, busca e desinstalação em lote
    │   ├── SideloadTab.kt      # Seleção e instalação de arquivos APK
    │   ├── FileManagerTab.kt   # Explorador de arquivos, barra de armazenamento, push/pull
    │   └── TerminalTab.kt      # Terminal ADB shell e log de atividades
    └── theme/                  # Cores, tipografia e tema Material 3
```

---

## Compilação Local e Testes

### Requisitos
- **JDK 21**
- **Android SDK** (`compileSdk 36`, `targetSdk 36`, `minSdk 24`)
- **Gradle 9.3.1** (via wrapper `./gradlew`)

### Comandos

```bash
# Compilar APK de debug
./gradlew :app:assembleDebug

# Compilar APK de release
./gradlew :app:assembleRelease

# Executar testes unitários (JVM / Robolectric)
./gradlew :app:testDebugUnitTest
```

Os APKs gerados ficam disponíveis em:
- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

---

## CI/CD — GitHub Actions

O repositório inclui o workflow [`.github/workflows/android-release.yml`](.github/workflows/android-release.yml) para compilação automática e publicação de Releases no GitHub.

### Gatilhos
- **Push** nas branches `main` ou `master`
- **Tags** no formato `v*` (ex.: `v1.0.0`)
- **Pull Requests** para `main` ou `master` (apenas build e artefatos)
- **Execução manual** (`workflow_dispatch`) com opção de informar a tag da release

### Assinatura do APK de Release (Opcional)
Por padrão, se nenhuma keystore estiver configurada, o workflow gera uma keystore automaticamente para assinar o APK de release. Para usar sua própria chave de assinatura, configure os seguintes **Repository Secrets** no GitHub:

| Secret | Descrição |
| :--- | :--- |
| `KEYSTORE_BASE64` | Arquivo `.jks` convertido em Base64 (alias `upload`) |
| `STORE_PASSWORD` | Senha da keystore |
| `KEY_PASSWORD` | Senha da chave privada |

Ao concluir o build, os arquivos `QuestCommander-release.apk` e `QuestCommander-debug.apk` são disponibilizados nos **Artifacts** da execução e publicados automaticamente em **GitHub Releases**.
