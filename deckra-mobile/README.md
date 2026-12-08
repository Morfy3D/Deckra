# DECKRA Mobile

Aplicativo **Android nativo em Kotlin** para acessar o DECKRA APP do PC pela rede Wi-Fi. É um protótipo de acesso antecipado e não é o mesmo aplicativo WebView da loja MORFY. A versão distribuída atualmente é a **1.0.3 (versionCode 37)**, em canal de testes e assinada com a chave debug.

<div align="center">
  <img src="https://img.shields.io/badge/DECKRA-MOBILE-6f4ad8?style=for-the-badge" alt="DECKRA Mobile">
  <img src="https://img.shields.io/badge/ANDROID-KOTLIN-3ddc84?style=for-the-badge&logo=android&logoColor=white" alt="Android Kotlin">
  <img src="https://img.shields.io/badge/STATUS-EARLY%20ACCESS-c28b31?style=for-the-badge" alt="Acesso antecipado">
</div>

O cliente apresenta as telas Início, Aplicativos, Microfone, Equalizador e Configurações; em paisagem, também oferece o modo DECKRA com os canais do controlador. O estado é consultado pelo PC enquanto há conexão ativa. A interface inclui controles de volume, mudo, seleção de aplicativos, controles de mídia e ajustes de equalizador, mas a disponibilidade de cada comando depende do protocolo implementado no PC.

### Controles de mídia do Android

Quando o celular está pareado ao DEKRA Desktop, o player dentro do app mostra o ícone/capa da fonte, título, artista, medidor VU e progresso. O VU usa o pico real `canais[].nivel` do canal cujo `alvo`/nome corresponde à fonte de mídia. Para a capa, o desktop precisa enviar imagem no objeto `midia`: Base64 em `capa_base64`, `cover_base64`, `artwork_base64`, `album_art_base64`, `thumbnail_base64` ou URL em `capa_url`, `cover_url`, `artwork_url`, `album_art_url`, `thumbnail_url`. Também são aceitos `capa`, `cover`, `artwork`, `album_art`, `thumbnail`, `imagem` e `image` como Base64/data URI, URL ou objeto com `url`, `uri`, `src` ou `base64`. O app baixa URLs em segundo plano, redimensiona a imagem e atualiza também a MediaSession. Sem uma imagem enviada pelo PC, o ícone do aplicativo continua sendo o fallback.

## Comunicação e pareamento

- Descoberta de PCs por broadcast UDP na porta **37891**, com a mensagem `DECKRA_DISCOVER_V2`.
- Conexão WebSocket em `ws://IP-DO-PC:37892/`.
- A primeira conexão usa PIN de seis dígitos exibido no PC.
- O aplicativo gera um identificador local para o dispositivo e guarda credenciais de pareamento nas preferências Android.
- O celular e o PC precisam estar na mesma rede local. O isolamento de clientes Wi-Fi pode bloquear o broadcast.

**Segurança:** o WebSocket atual é `ws://`, sem TLS. Use somente em uma rede privada confiável. Não exponha as portas 37891/UDP e 37892/TCP à internet.

## Compatibilidade da Bridge

O cliente atual usa o protocolo mais completo do DECKRA APP (estado `get_deckra`, opções de aplicativos, canais, microfone e equalizador). O servidor simples presente em `deckra-bridge/Program.cs` ainda é uma implementação menor: valida o PIN de cada conexão, não emite nem valida o token persistente esperado pelo cliente e não implementa todo o conjunto de comandos do aplicativo. O comando `set_equalizer` retorna explicitamente `NotSupportedException`.

Por isso, o APK e a Bridge são componentes em desenvolvimento e precisam estar alinhados com uma versão compatível do DECKRA APP no PC. Não considere que todas as telas do aplicativo já funcionam com o serviço de demonstração incluído no repositório.

## Atualizações pelo próprio aplicativo

O cliente consulta automaticamente o manifesto mobile/versao.json na branch main deste repositório ao iniciar, e permite uma nova verificação manual em **Ajustes → Atualizações → Verificar agora**:

`https://raw.githubusercontent.com/Morfy3D/Deckra/main/mobile/versao.json`

O manifesto informa versão, versionCode, URL do APK, tamanho, SHA-256 e notas. O aplicativo só oferece a atualização quando o `versionCode` remoto é maior que o instalado e os metadados do APK são válidos. Antes de abrir o instalador do Android, o app verifica o tamanho e o SHA-256 do arquivo baixado. A instalação ainda exige autorização do usuário para instalar apps de fontes externas.

**Distribuição atual — 1.0.3 / versionCode 37:**
- [Baixar APK diretamente](https://raw.githubusercontent.com/Morfy3D/Deckra/main/mobile/DECKRA-Mobile.apk)
- [Abrir release de testes](https://github.com/Morfy3D/Deckra/releases/tag/deckra-mobile-preview)
- APK de prévia com assinatura debug e identificador de pacote separado: `com.velasmart.deckramobile.preview`. Ele é instalado como um segundo aplicativo, ao lado da versão normal, e não tenta substituí-la.
- O atualizador interno só recebe builds **release assinadas com a chave estável** configurada nos secrets do repositório. Builds debug nunca são publicadas no manifesto de atualização.

Para configurar a assinatura sem colocar a chave privada no repositório, use o script `scripts/configurar-atualizacao-mobile.ps1` na raiz do clone:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\configurar-atualizacao-mobile.ps1
```

O script procura o keystore local, verifica o SHA-256 do certificado contra o APK atualmente instalado (quando há um celular conectado por ADB) ou contra o APK publicado, configura os quatro secrets no GitHub e inicia o workflow de release. Requisitos: GitHub CLI autenticado (`gh auth login`), JDK 17 (`keytool`) e Android SDK Build-Tools (`apksigner`). Também aceita o caminho explícito de um keystore com `-KeystorePath` e o alias com `-KeyAlias`. A chave privada nunca é enviada ao repositório; somente aos secrets de Actions.

**Não gere uma chave nova para tentar atualizar a instalação atual.** O Android só aceita atualização por cima quando o certificado é o mesmo. Se a chave debug temporária usada na instalação foi perdida, será necessária uma reinstalação única com a nova assinatura; depois disso, as atualizações pelo próprio app funcionam normalmente. O script interrompe a configuração quando o certificado não confere, em vez de publicar uma atualização que o Android recusaria.

## Build e distribuição

O workflow `.github/workflows/deckra-mobile-apk.yml` executa build em pushes para `main`, em pull requests que alteram `deckra-mobile/**`, `deckra-bridge/**` ou o próprio workflow, e também pode ser iniciado manualmente. Pull requests executam validação, mas não publicam APK nem release. Após um push válido em `main`, o workflow publica o APK e a Bridge Windows; sem a chave de assinatura estável, a publicação é feita no canal de prévia.

**Ambiente usado pelo workflow:**
- Android: JDK 17, Gradle 8.9 e Android SDK 35.
- Bridge Windows: .NET 8, publicação `win-x64`, self-contained e single-file.
- A Bridge é empacotada em `DeckraBridge-Windows.zip`, com painel, serviço e `Install-Bridge.ps1`.

Para gerar APK de release que possa atualizar a instalação assinada existente, configure os secrets:

- `DECKRA_ANDROID_KEYSTORE_BASE64`
- `DECKRA_ANDROID_KEYSTORE_PASSWORD`
- `DECKRA_ANDROID_KEY_ALIAS`
- `DECKRA_ANDROID_KEY_PASSWORD`

Com os quatro secrets válidos, o workflow gera APK assinado e publica os arquivos na release de pré-lançamento [`deckra-mobile-latest`](https://github.com/Morfy3D/Deckra/releases/tag/deckra-mobile-latest). Sem a chave estável, gera APK debug e publica uma prévia em [`deckra-mobile-preview`](https://github.com/Morfy3D/Deckra/releases/tag/deckra-mobile-preview). Depois da publicação, a etapa de manifesto copia o APK para `mobile/DECKRA-Mobile.apk` e atualiza `mobile/versao.json` com o versionCode, o tamanho e o SHA-256 correspondentes. APK debug não substitui uma instalação assinada com outra chave.

## Instalação inicial e Bridge Windows

1. Baixe o APK e o arquivo `DeckraBridge-Windows.zip` da release de prévia ou da release assinada.
2. Extraia o ZIP Windows e mantenha os executáveis na mesma pasta.
3. Execute `Install-Bridge.ps1` em PowerShell como Administrador na primeira configuração, se necessário. O script registra a URL ACL e libera TCP 37892 e UDP 37891 para rede privada.
4. Inicie a Bridge no PC e confira se o firewall permite a comunicação na rede privada.
5. Abra o DECKRA Mobile no celular conectado à mesma rede Wi-Fi, toque em Procurar e informe o PIN apresentado pelo PC quando solicitado.

## Limitações atuais

- Protótipo de acesso antecipado; a compatibilidade completa depende do protocolo disponível na versão do DECKRA APP no PC.
- O servidor simples da Bridge não implementa ainda todos os comandos solicitados pela interface Android.
- O equalizador existe na interface, mas o comando `set_equalizer` do servidor simples não possui driver de processamento instalado.
- Não há túnel externo, conta na nuvem ou relay pela internet.
- A comunicação WebSocket não usa TLS; mantenha a Bridge em rede privada confiável.
- O mapeamento direto de potenciômetros/teclas físicas e a integração completa com perfis do DECKRA Desktop dependem da aplicação compatível no PC.

## Referências

- [README principal do DECKRA](../README.md)
- [Workflow DECKRA Mobile + Bridge](../.github/workflows/deckra-mobile-apk.yml)
- [Releases do DECKRA Mobile](https://github.com/Morfy3D/Deckra/releases)
