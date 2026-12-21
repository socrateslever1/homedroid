# Distribuição do fork brasileiro

Este fork usa `pt-BR` como idioma inicial, mantendo as escolhas de idioma salvas e o catálogo inglês como fallback. O atualizador do APK consulta somente `socrateslever1/homedroid` para encontrar novas versões; a identidade do pacote (`dev.homedroid`) foi preservada.

## Assinatura de produção

Use uma chave exclusiva e permanente para o ServerDroid deste fork. Se já existir uma chave usada em instalações deste fork, reutilize-a. Não use a chave de depuração nem a chave do projeto original. Guarde uma cópia criptografada da chave e das credenciais fora do GitHub.

Se ainda não existir uma chave, gere-a em uma máquina confiável com o JDK:

```sh
keytool -genkeypair -v -keystore homedroid-release.jks -storetype JKS -alias homedroid -keyalg RSA -keysize 3072 -validity 10000
```

Em Settings → Secrets and variables → Actions do fork, configure os quatro secrets exigidos pelo workflow `Release`:

- `HOMEDROID_KEYSTORE_B64`: conteúdo da keystore codificado em Base64 (sem quebras de linha).
- `HOMEDROID_KEYSTORE_PASSWORD`: senha da keystore.
- `HOMEDROID_KEY_ALIAS`: alias da chave.
- `HOMEDROID_KEY_PASSWORD`: senha da chave.

Não envie a keystore, Base64 ou senhas ao código, ao histórico Git ou aos logs. Base64 não é criptografia. O workflow de publicação falha quando a keystore não está configurada. Os artefatos do workflow `Build` são destinados a teste e podem ter assinatura de depuração; não devem ser publicados como atualizações.

## Publicação

1. Atualize `versionCode` e `versionName` em `app/build.gradle.kts` para uma versão monotonicamente superior às já distribuídas, com tag correspondente `v<versionName>`; o atualizador compara a parte numérica da versão, portanto apenas mudar um sufixo beta não garante que seja detectada como nova.
2. Execute os testes de localização e Gradle, incluindo lint. Publique a tag somente após configurar os secrets e verificar as configurações de Actions deste fork.
3. O workflow `Release` gera os APKs por arquitetura e publica os arquivos e SHA256SUMS nas [Releases do fork](https://github.com/socrateslever1/homedroid/releases). Verifique com `apksigner verify --print-certs arquivo.apk` se o certificado coincide com a chave de produção permanente antes de distribuir.
4. Teste instalação limpa e atualização sobre a versão anterior assinada pelo fork, preservando dados. Não troque a chave a cada versão.

## Migração da edição original

O Android impede instalar um APK de mesmo pacote assinado por chave diferente sobre uma instalação existente. Se o aparelho usa a edição original, faça backup dos dados por meios compatíveis antes de qualquer desinstalação. Não desative a verificação de assinaturas. A instalação limpa do fork será atualizável pelas próximas versões assinadas com a mesma chave.

O código original e os créditos permanecem sob GPL-3.0. Dependências e módulos de terceiros mantêm seus próprios canais e licenças.
