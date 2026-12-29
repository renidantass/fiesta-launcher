# Fiesta Launcher

Launcher Android para a central multimídia do New Fiesta, com interface em português para telas de 1280 × 720. Inclui mapa offline de São Paulo, rádio, mídia, atalhos e painel do veículo. As leituras de portas e climatização dependem dos serviços disponíveis no firmware da central.

## Compilar

Use Bash, JDK 17, zip, Android SDK Platform 35 e Build Tools 35.0.0. Configure `JAVA_HOME` e `ANDROID_HOME` para as instalações locais. Para selecionar outra versão das ferramentas instaladas, defina `BUILD_TOOLS_VERSION`.

1. Gere `offline/sp.bin` e `offline/cidades.tsv` conforme o [guia do mapa](offline/README.md).
2. Execute `./build.sh test` para rodar os testes Java com asserções.
3. Execute `./build.sh` para gerar e verificar `build/PainelAuto.apk`.

O script cria uma chave local de depuração em `debug.jks` se ela estiver ausente. Guarde a chave usada na instalação original para assinar atualizações. A chave e os APKs ficam fora do Git.

## Estrutura

- `src/` contém o código Java, a foto do carro e os recursos Android.
- `compileOnly/imotor/` oferece assinaturas de compilação para as APIs do firmware. Essas classes não entram no APK.
- `bootlogos/` contém as imagens de inicialização usadas pelo aplicativo.
- `tests/` reúne os testes do launcher.

O mapa utiliza dados do OpenStreetMap e do IBGE. Consulte as [informações de atribuição](offline/README.md). A foto, os logotipos e o áudio têm origens próprias. Confira as permissões de redistribuição antes de publicar esses recursos.
