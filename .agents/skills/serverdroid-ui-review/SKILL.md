---
name: serverdroid-ui-review
description: Revisar alterações de UI com evidências, prevenção de regressões e verificação de publicação.
---
# Revisão
1. Ler AGENTS.md e padrões; revisar diff e escopo sem modificar o código nesta etapa.
2. Aplicar checklists dos revisores localization e microcopy em .agents/reviewers.
3. Verificar paridade de idiomas, chaves, dados intactos, interação, acessibilidade e concisão.
4. Rodar testes de regressão e registrar resultado real; solicitar revisor independente quando disponível.
5. Bloquear aprovação se testes falharem, houver texto técnico indevido, idioma misturado novo ou truncamento crítico. Registrar legado não resolvido.
6. Verificar release e assinatura antes de afirmar publicação.
