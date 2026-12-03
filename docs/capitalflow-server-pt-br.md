# CapitalFlow Server

Integração em desenvolvimento com o projeto https://github.com/socrateslever1/CapitalFlow. A fundação do modo de build privado foi implementada na main do CapitalFlow (80e03bd6667b39f7ca02362e6f9495226b08a9b5).

Não disponibilizar no catálogo instalável antes de validar o backend local com as migrações PostgreSQL, Auth, REST, Storage, Realtime e Edge Functions, RLS, isolamento, auditoria, restauração e testes reais em Android. A edição cloud não deve ser usada como fallback no modo server. A loja não deve importar dados pessoais da produção automaticamente.

## CapitalFlow Cloud (0.9.9.3-beta, em preparação)

Frontend original fixado no commit [2aeef50](https://github.com/socrateslever1/CapitalFlow/commit/2aeef508f966fd8aaac10c66a77b0143653ec863). Compilado em CI e empacotado como artefato público, sem credenciais administrativas. O catálogo do APK assinado recebe o SHA-256 do artefato. O instalador verifica o hash antes de extrair e troca o diretório ativo atomicamente. O servidor Caddy escuta apenas em 127.0.0.1:3005; abra pelo botão da loja no próprio celular. Nenhum banco é criado ou migrado. Não exponha HTTP financeiro na LAN. Uma implantação externa exige HTTPS, origem aprovada para Auth e validação das integrações. A variante não implementa os endpoints /api locais, e o funcionamento de autenticação e operações reais deve ser validado com uma conta de teste. O servidor integral não está disponível.
