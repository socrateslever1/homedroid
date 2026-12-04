# CapitalFlow Server

Integração em desenvolvimento com o projeto https://github.com/socrateslever1/CapitalFlow. A fundação do modo de build privado foi implementada na main do CapitalFlow (80e03bd6667b39f7ca02362e6f9495226b08a9b5).

Não disponibilizar no catálogo instalável antes de validar o backend local com as migrações PostgreSQL, Auth, REST, Storage, Realtime e Edge Functions, RLS, isolamento, auditoria, restauração e testes reais em Android. A edição cloud não deve ser usada como fallback no modo server. A loja não deve importar dados pessoais da produção automaticamente.

## CapitalFlow Cloud (0.9.9.4, em preparação)

Frontend original fixado no commit [2aeef50](https://github.com/socrateslever1/CapitalFlow/commit/2aeef508f966fd8aaac10c66a77b0143653ec863). Compilado em CI e empacotado como artefato público, sem credenciais administrativas. O catálogo do APK assinado recebe o SHA-256 do artefato. O instalador verifica o hash antes de extrair e troca o diretório ativo atomicamente. O servidor Caddy escuta apenas em 127.0.0.1:3005; abra pelo botão da loja no próprio celular. Nenhum banco é criado ou migrado. Não exponha HTTP financeiro na LAN. Uma implantação externa exige HTTPS, origem aprovada para Auth e validação das integrações. A variante não implementa os endpoints /api locais, e o funcionamento de autenticação e operações reais deve ser validado com uma conta de teste. O servidor integral não está disponível.

## Atualizações independentes (HomeDroid BR 0.9.9.6)

O APK instala inicialmente o pacote de bootstrap já verificado. O canal estável verifica o marcador público de produção em https://capflow.pages.dev/version.json a cada 30 minutos na CI, exige o Quality Gates bem-sucedido para o commit publicado e recompila a fonte exata. O manifesto é assinado em um job separado com a chave de assinatura do APK. O Android valida a assinatura com seu próprio certificado, o marcador de produção, tamanho e SHA-256 antes de instalar. O servidor verifica o canal a cada 15 minutos enquanto ativo e habilitado; a opção automática pode ser desativada na loja. O botão Atualizar usa o mesmo canal. O pacote anterior é preservado e restaurado se a verificação HTTP falhar; o banco e a origem local não mudam. Abas antigas podem precisar ser recarregadas. O servidor integral continua indisponível; autenticação e integrações exigem teste em aparelho físico.
