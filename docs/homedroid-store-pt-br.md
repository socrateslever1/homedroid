# HomeDroid Store — primeira etapa

Loja nativa com busca, descrições em português, filtro de instalados, compatibilidade de CPU e estimativa de espaço interno. A API web recebe os mesmos dados; o instalador verifica novamente os requisitos. O catálogo e suas receitas existentes permanecem dentro do APK, sem scripts arbitrários remotos.

Uma instalação nova só termina sem erro quando todos os processos previstos estiverem em execução e o endpoint HTTP local responder, com limite de três minutos. Uma resposta HTTP não prova autenticação nem funcionamento de todos os recursos. Em caso de timeout, os arquivos são mantidos e o supervisor pode recuperar o serviço. Instalações duplicadas não repetem a receita. O status nativo é atualizado por verificações locais periódicas em uma thread separada.

Contas, pareamento, HTTPS, DNS e fontes externas continuam exigindo decisões pessoais. O espaço estimado não garante o tamanho final. Rollback transacional, catálogo remoto assinado, isolamento de dependências e a validação de cada serviço em aparelhos reais ainda são necessários. A interface web ainda precisa consumir os novos campos da API.

## Validação

Testar ABI incompatível, falta de espaço, porta ocupada, falha de rede, inicialização lenta, restart e preservação de dados. Testar cada um dos 13 serviços em dispositivos compatíveis. Não publicar antes do build e lint aprovados; a nova versão beta de compatibilidade deve ser preservada.
