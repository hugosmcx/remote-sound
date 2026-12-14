# Remote Sound

Remote Sound é um player e gerenciador de biblioteca de músicas. O próprio usuário é responsável pelos arquivos de áudio e pelo catálogo.

## Estado atual

O app carrega o catálogo UTF-8 configurado, resolve caminhos relativos a partir da URL da lista e salva artistas, álbuns e faixas em um banco Room local. A URL é salva localmente. A navegação é organizada em artistas → álbuns → faixas. O catálogo salvo é exibido mesmo sem conexão e pode ser atualizado na tela de configurações.

Ao tocar em uma faixa ainda não baixada, o app a baixa para a pasta privada `files/offline-audio` e então inicia a reprodução local. O caminho é salvo no Room, preservado ao atualizar o catálogo quando a faixa permanece a mesma, e a faixa fica disponível offline enquanto o app estiver instalado. O uso de armazenamento cresce conforme as faixas baixadas.

Imagens de perfil e capas de álbum são armazenadas em `files/artwork-cache` para reutilização entre sessões. Em Configurações, a ação **Apagar dados locais** remove o catálogo salvo, os áudios offline, as imagens e o cache de reprodução; a URL do catálogo é mantida.

A reprodução usa ExoPlayer e `MediaSessionService` do AndroidX Media3, com controles na notificação e cache de áudio LRU limitado a 250 MB para reprodução remota. No Android 13 ou superior, o app solicita permissão de notificações ao iniciar a reprodução.

O acesso HTTP sem TLS está habilitado para o servidor de desenvolvimento informado. Use HTTPS antes de disponibilizar o app fora da rede local. No Emulador Android, `localhost` aponta para o próprio emulador; o servidor deve ser acessado pelo IP ou domínio alcançável pelo emulador. O endereço de teste validado é `http://10.2.25.218/rs/lista.txt`.

## Formato do arquivo lista.txt

Cada linha de dados usa um dos formatos abaixo:

```
artista|Nome Do Artista|./caminho-da-imagem-do-artista.jpg
album|Nome do Album|Gravadora|Ano|./caminho-da-imagem-da-faixa.jpg
faixa|Número da Faixa|Nome|Gênero|./caminho-do-arquivo-de-audio.mp3
```

Cada artista contém seus álbuns e faixas. O exemplo abaixo mostra dois artistas, cada um com dois álbuns e três faixas por álbum.

```
artista|Waguinho|./waguinho/perfil.jpg

album|Meu Coração é Teu (Ao vivo)|EMI Music Brasil LTDA|2004|./waguinho/meu-coracao-e-teu/capa.jpg
faixa|1|Um Coração|Pagode|./waguinho/meu-coracao-e-teu/01.mp3
faixa|2|Mina de Fé|Pagode|./waguinho/meu-coracao-e-teu/02.mp3
faixa|3|Saudade Tá Batendo|Pagode|./waguinho/meu-coracao-e-teu/03.mp3

album|Receita da Felicidade|EMI Music Brasil LTDA|2001|./waguinho/receita-da-felicidade/capa.jpg
faixa|1|Kid Brilhantina|Pagode|./waguinho/receita-da-felicidade/01.mp3
faixa|2|Não Quero Nada|Pagode|./waguinho/receita-da-felicidade/02.mp3
faixa|3|Primeira Estrela|Pagode|./waguinho/receita-da-felicidade/03.mp3

artista|Soweto|./soweto/perfil.jpg

album|Farol Das Estrelas|EMI Music Brasil LTDA|1999|./soweto/farou-das-estrelas/capa.jpg
faixa|1|Farol das Estrelas|Pagode|./soweto/farou-das-estrelas/01.mp3
faixa|2|Não Foi A Toa|Pagode|./soweto/farou-das-estrelas/02.mp3
faixa|3|Tudo Fica Blue|Pagode|./soweto/farou-das-estrelas/03.mp3

album|Refém Do Coração|EMI Music Brasil LTDA|1997|./soweto/refem-do-caracao/capa.jpg
faixa|1|Ilusão|Pagode|./soweto/refem-do-caracao/01.mp3
faixa|2|Chuva de Verão|Pagode|./soweto/refem-do-caracao/02.mp3
faixa|3|Rachadinho|Pagode|./soweto/refem-do-caracao/03.mp3
```

Os caminhos podem ser relativos (./), de raiz (/) ou apontando para outro endereço da internet (https://outrosite.com.br/musica.mp3)


URL com um exemplo de lista e arquivos:
http://10.2.25.218/rs/lista.txt