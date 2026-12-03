# Plano de evolução — HomeDroid BR

## 0.9.9.5 — em validação
Central de diagnóstico, logs recentes, alertas de saúde e recuperação limitada opt-in. Preservar assinatura e os 18 serviços existentes.

## Etapas prioritárias ainda não implementadas
- Backup e restauração integral: cópias consistentes com serviços parados ou dumps próprios do banco, criptografia por senha, manifesto de integridade, SAF, staging, rollback e testes. Não copiar chaves Android Keystore como se fossem portáveis.
- Usuários, papéis e auditoria: administrador, operador, leitor; autorização em rotas, WebSocket e MCP, revogação de sessões, migração segura da conta única. Não confundir autenticação do painel com a das aplicações.
- HTTPS: TLS via domínio/túnel ou rede privada, certificados confiáveis e renovação. Não desativar validação; portas privilegiadas não garantidas sem root.
- Bancos: PostgreSQL e Valkey, console gráfico autenticado e loopback, Adminer, dump/restauração. CapitalFlow Server integral condicionado a compatibilidade do backend, migrações, RLS, isolamento e recuperação.
- Observabilidade: registros persistentes pesquisáveis e rotacionados, ocultação de segredos, métricas históricas, alertas por serviço. Central inicial não é SIEM.
- Loja: Copyparty, Restic, Gatus, PocketBase, Gitea, FreshRSS, Actual Budget, Memos, Node-RED, Uptime Kuma. Validar Alpine/PRoot, autenticação, consumo e versões.

## Recursos adicionais sugeridos
- Agendador de tarefas de manutenção e rotinas.
- DNS local, descoberta de serviços, proxy reverso autenticado.
- Cluster multiaparelho, failover com fencing e alertas de nó indisponível.
- Cotas por serviço, armazenamento externo, testes de velocidade da LAN.
- Cofre de segredos e tokens limitados por integração.
- Terminal com sessões revogáveis, histórico pesquisável e chaves SSH.
- Arquivos com links temporários autenticados e limites de transferência.
- Assistente local para diagnóstico somente leitura; manutenção exige aprovação.

Cada recurso depende de compilação, testes de segurança e integração e, quando necessário, testes físicos. Não há promessa de datas nem de compatibilidade irrestrita.
