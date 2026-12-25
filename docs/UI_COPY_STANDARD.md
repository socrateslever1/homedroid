# Padrão de interface — ServerDroid

## Regras obrigatórias
- Português brasileiro é o padrão inicial; respeitar escolha explícita de inglês. O painel acompanha o idioma do app após recarregar.
- Rótulos de ação: verbo claro, normalmente até 3 palavras. Títulos: até 5 palavras. Descrição de configuração: uma frase, preferencialmente até 80 caracteres. Se o título e o valor já explicam, omitir descrição. Exceções: riscos de segurança, exclusão irreversível e consentimento devem ser explicados com precisão; não truncar advertências.
- Não repetir título, estado ou opção selecionada na descrição. Sem histórico de desenvolvimento, justificativa técnica, instruções do prompt, mensagens de agente ou propaganda na interface.
- Termos consistentes: Visão geral, Módulos, Configurações, Atualizar, Atualizado, Verificando, Remover, Desativar, Salvar, Voltar, Painel. Não misturar inglês e português em rótulos.
- Preservar marcas, siglas necessárias (SSH, DNS, APK, MCP), comandos, caminhos, nomes e dados do usuário. Logs técnicos permanecem intactos; apresentar erros claros nos avisos primários e detalhes técnicos em registro separado.
- Android: recursos EN/PT-BR com placeholders equivalentes. Para migração de legado, usar tr(pt,en) apenas como transição, não marcar tela como migrada sem recursos completos.
- Painel: catalogue fragmentos literais revisados em dashboard-pt-BR.json; jamais tradução por substituição de dados em tempo de execução, MutationObserver, IA remota ou manipulação de campos e comandos. Preservar seletores, IDs, rotas, estados, parâmetros, eventos e lógica.
- Testar em 320–430 px, tablet, desktop, fonte ampliada (1,3x), modo claro/escuro, menus, tooltips, textos acessíveis, diálogos, carregamento, erro, vazio e confirmação. Não alegar validação visual sem execução real.
- Toda alteração em UI acompanha tradução, teste e changelog. Baseline de legado só pode diminuir, salvo exceção técnica documentada.

## Glossário PT-BR
- Tailscale: "app gratuito que liga seus aparelhos numa rede privada"; evitar "tailnet" na interface — usar "seus aparelhos" / "rede Tailscale".
- Publicação do painel: Desligado, Privado (só seus aparelhos) e Público (qualquer pessoa na internet, Funnel).
- Chave do Tailscale: "chave de autenticação"; token de assistentes/túnel: "chave de acesso (token)".
- Proteção de tela: "marca na tela" (não "burn-in"); a Dock usa "OLED".

## Exemplo
Antes: "Idioma do app no celular. Inglês é o padrão; Português (Brasil) continua disponível em Configurações..."
Depois: "Escolha o idioma da interface." O valor selecionado aparece separadamente.

## Aceite e evidência
Rodar node --test tests/*.test.cjs e ./gradlew testDebugUnitTest lintDebug. Conferir o painel em ambos os idiomas após recarregar, a loja, as configurações e o fluxo que mudou. Registrar testes reais e pendências. Revisão independente é exigida quando disponível; se não houver revisor, registrar essa limitação. Commit não comprova publicação do APK.
