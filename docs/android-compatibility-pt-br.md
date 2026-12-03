# Compatibilidade Android — proposta de expansão

A versão publicada 0.9.7-beta continua com Android 10 (API 29) como mínimo. Este branch experimental reduz o mínimo para Android 9 (API 28), mantendo targetSdk 36, package name e a configuração de assinatura existente. Não publicar como suporte confirmado antes da validação.

- Os quatro scripts nativos usam API 28, para alinhar binários ao SDK mínimo do APK.
- A biometria no Android 9 utiliza a consulta de impressões digitais; PIN permanece disponível. O estado térmico do sistema aparece como desconhecido onde a API não existe; a leitura de temperatura independente permanece.
- ARM64, ARMv7 e x86_64 permanecem previstos. x86 de 32 bits não está implementado nos compiladores nem na seleção de arquitetura dos módulos. O APK universal só inclui as arquiteturas compiladas.
- Android 8/8.1 e anteriores exigem auditoria adicional de APIs, WebView, bibliotecas nativas e dependências externas. Não basta reduzir minSdk.
- Android TV, Google TV e Wear OS não são certificados por esta mudança; precisam de avaliação própria de interface, permissões, execução e hardware.

## Critérios para aprovação

1. Lint Android sem erros NewApi, testes unitários e Node completos.
2. Compilação dos binários e APKs para as três ABIs e do runtime de IA compatível.
3. Instalação e abertura em Android 9, Android 10 e Android recente. Validar início/parada do servidor, acesso autenticado ao painel, SSH/SFTP, armazenamento, atualização assinada e reinício. Testar ARMv7 em hardware ou emulador compatível; ausência de sensor não pode causar falha.
4. Testar módulos separadamente: câmera, serviços de rede, proot e aplicações Linux; os requisitos de módulos externos podem ser maiores que o mínimo do aplicativo. Testar também ausência de recursos e encerramento em segundo plano.
5. Só então integrar à main, incrementar versão e publicar usando a chave permanente já cadastrada. Não substituir o APK estável nem reutilizar sua tag.
