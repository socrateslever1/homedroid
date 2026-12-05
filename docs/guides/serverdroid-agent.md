# ServerDroid Agent — primeira etapa

O agente do painel MCP usa os modelos já disponíveis. Em **Editar memória**, o proprietário pode salvar até 4.000 caracteres de contexto ou preferências em SQLite privado do celular. Deixe o campo vazio para apagar. A opção **Usar memória local** é desligada por padrão e só funciona com um modelo local, inclusive quando existe fallback para a nuvem. Alterar a opção inicia uma nova conversa. A memória é compartilhada pelo proprietário autenticado do painel, não por usuários independentes; não armazene senhas, tokens ou dados sensíveis de terceiros. Não é memória automática de conversas.

As rotinas existentes (IA → Rotinas) já oferecem agendamentos e entregas via Telegram, ntfy e caixa de relatórios. A fila agora limita solicitações pendentes e rejeita duplicatas; o modelo é escolhido uma vez por execução, evitando fallback de e-mail para a nuvem no meio de uma rotina. Ações MCP que alteram o servidor continuam exigindo aprovação. A execução depende do serviço Android ativo e das políticas de bateria do aparelho.

Próximas etapas: memória de conversas com isolamento, rotinas agentivas com escopo explícito, permissões granulares, notificações locais, integração CapitalFlow autorizada e homologação de aplicativos externos. Nenhuma instalação Hermes/n8n está incluída nesta etapa.

A opção **Somente modelo local** nas rotinas impede fallback para provedores externos; não impede conexões com as fontes selecionadas ou canais de entrega autorizados. O modelo de diagnóstico do telefone começa com essa opção marcada. O agendador usa gravação atômica e não sobrescreve silenciosamente arquivos JSON corrompidos.
