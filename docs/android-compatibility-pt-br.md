# Compatibilidade Android

A versão 0.9.8-beta reduz o SDK mínimo para 28 (Android 9). As compilações e os testes automatizados das alterações de compatibilidade foram aprovados. A validação em aparelhos reais ainda está pendente. A versão 0.9.7-beta mantém Android 10 como mínimo.

- ARM64, ARMv7 e x86_64; x86 de 32 bits não implementado.
- Repetidor Wi-Fi configurável exige Android 10 ou superior. No Android 9, o recurso é desabilitado de modo explícito.
- IA local depende de arquitetura de 64 bits, memória e suporte térmico. Android 9 utiliza a temperatura da bateria como proteção alternativa.
- Android 8 e anteriores, Android TV, Google TV e Wear OS não são certificados.

## Validação de campo pendente

Instalar e atualizar em Android 9, 10 e recente com a assinatura de produção; verificar início/parada do servidor, autenticação, SSH/SFTP, armazenamento, reinício e módulos opcionais. Testar ARMv7 em hardware compatível e ausência de sensores. Não classificar como versão estável antes da validação.
