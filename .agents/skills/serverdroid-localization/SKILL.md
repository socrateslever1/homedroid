---
name: serverdroid-localization
description: Localizar Android e painel web em PT-BR e inglês sem regressões de comportamento.
---
# Localização
1. Ler AGENTS.md, docs/i18n.md e docs/UI_COPY_STANDARD.md.
2. Inspecionar a tela completa, estados, botões, menus, tooltips, acessibilidade e mensagens.
3. Android: manter recursos pareados e placeholders posicionais; migrar legado progressivamente.
4. Painel: usar o catálogo revisado de fragmentos de interface; nunca traduzir conteúdo de usuários, logs ou identificadores.
5. Reduzir o baseline de legado, nunca ocultar novas ocorrências; verificar os dois idiomas e cache após recarregar.
6. Executar testes i18n, Node e Gradle; registrar cobertura e limitações.
