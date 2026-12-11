# Salvaí

Salva vídeos e áudios de links no celular. No Instagram, TikTok, YouTube, X ou em outro app,
toque em **Compartilhar → Salvar com o Salvaí**, escolha **Vídeo** ou **Só o áudio (MP3)**, e pronto:
o arquivo vai para a galeria (`Filmes/Salvaí`) ou para as músicas (`Música/Salvaí`).

## Vários de uma vez

A ideia principal: juntar um monte de links e deixar baixando.

- **Colar vários links** no campo (um por linha ou misturados com texto): o botão vira “Baixar N links”.
- **Conversa do WhatsApp**: na conversa, ⋮ → Mais → Exportar conversa → *sem mídia* → Salvaí.
  Ele lê o `.txt` (ou o `.zip`), tira os links repetidos e mostra a lista para desmarcar o que não quer.
- **Prints**: compartilhe um ou vários prints com o Salvaí (ou use **Ler prints**). O texto é lido no
  próprio celular, sem internet, e links quebrados em duas linhas são juntados.
  A leitura de imagem pode trocar letras (`w`/`W`, `l`/`I`): confira os links antes de baixar.
- Os downloads entram numa **fila, dois por vez**. Dá para cancelar um ou todos.

> Antes se chamava **TudoBaixa** e dependia de um servidor na nuvem. Os sites de vídeo bloqueiam
> servidores gratuitos de nuvem, então o download falhava. O Salvaí roda o
> [yt-dlp](https://github.com/yt-dlp/yt-dlp) **no próprio celular**, pela internet de quem usa:
> sem servidor, sem conta, sem custo.

## Como funciona

- **Kotlin + Jetpack Compose**, um app Android nativo e pequeno.
- **ML Kit Text Recognition** (modelo embutido) lê os links dos prints sem mandar a imagem para lugar nenhum.
- **[youtubedl-android](https://github.com/JunkFood02/youtubedl-android)** traz o yt-dlp com Python e
  ffmpeg embutidos (é por isso que o APK tem cerca de 65 MB).
- O download roda no **WorkManager**: continua com a tela desligada, mostra o progresso na notificação,
  pode ser cancelado e espera a internet voltar se cair.
- Vídeo: melhor qualidade até 1080p, em MP4. Áudio: MP3 na melhor qualidade.
- **O motor se atualiza sozinho** uma vez por dia (e na hora, se um download falhar), baixando o yt-dlp
  direto das releases do GitHub. Não usa a API do GitHub, que limita 60 consultas por hora por IP e
  falhava na internet do celular. Se a versão nova não rodar no aparelho, volta para a anterior.
  Também dá para forçar em **⋮ → Atualizar o motor**.
- Se um download falhar, ele atualiza o motor e tenta mais uma vez por outro caminho. Em **Detalhes**
  dá para ver e copiar o erro completo.

## Instalar

Baixe o APK em [Releases](../../releases) ou na aba **Actions** (artefato `salvai-apk`):

- `app-arm64-v8a-release.apk`: quase todos os celulares dos últimos anos;
- `app-armeabi-v7a-release.apk`: celulares bem antigos (32 bits).

É preciso permitir “instalar apps desconhecidos”. Uso pessoal: não está na Play Store.

## Compilar

Requer JDK 17 e o Android SDK.

```bash
./gradlew assembleRelease                # APKs em app/build/outputs/apk/release/
./gradlew assembleDebug -Pemulador       # inclui x86_64, para testar no emulador do PC
```

Para assinar com a sua chave, coloque em `~/.gradle/gradle.properties` (nunca no repositório):

```properties
SALVAI_STORE_FILE=C:/caminho/para/salvai.jks
SALVAI_STORE_PASSWORD=...
SALVAI_KEY_ALIAS=...
SALVAI_KEY_PASSWORD=...
```

Sem isso, o APK sai assinado com a chave de debug da máquina: instala normalmente, mas uma versão
compilada em outra máquina não atualiza por cima.

## Limites

- Conteúdo privado ou que exige login (stories, perfis fechados) não baixa.
- Use para guardar o que você tem direito de guardar.
