# HomeDroid Store

A biblioteca usa exclusivamente as receitas locais existentes de 13 serviços de código aberto, com componentes básicos gratuitos. Pacotes são obtidos do Alpine, imagens de registries públicos e binários das releases upstream; não há cadastro obrigatório em serviço pago para instalar. Serviços externos, domínio, energia e internet podem ter custos próprios. O catálogo permanece dentro do APK. Não são baixados APKs aleatórios nem executados scripts de catálogo remoto.

## Fluxo

Pesquisa por nome/categoria na loja nativa e no painel. Verificação prévia de ABI, espaço estimado e portas; Immich também verifica PostgreSQL e Valkey. Download e preparação do Alpine, instalação dos pacotes/imagens, configuração das receitas existentes, inicialização e verificação local. Status de resposta é distinto de configuração pessoal. Stalwart não inicia sem domínio e plano de configuração; a loja abre o assistente de e-mail. Vaultwarden exige HTTPS; aria2 expõe RPC local, não uma interface web. Abertura de apps web exige resposta positiva do serviço. A origem de cada projeto é acessível na tela de gerenciamento.

As imagens OCI já validam digest de camadas. A troca de diretórios mantém a imagem anterior até a substituição e recupera a imagem anterior se a troca for interrompida. Isso NÃO equivale a rollback de bancos de dados, pacotes Alpine ou migrações. Instalações interrompidas antes da marca de instalação podem ser repetidas; receitas que preservam configuração não a sobrescrevem. O supervisor existente reinicia processos que falham.

## Limitações e validação

A configuração de conta, pareamento, HTTPS, DNS e fontes externas depende de escolhas pessoais. A estimativa de espaço não garante o tamanho final. O ambiente Alpine é compartilhado, e atualizações de pacotes podem afetar outros apps; rollback transacional de dados, isolamento completo, catálogo remoto assinado e testes físicos dos 13 serviços continuam pendentes. Testes automatizados e lint são obrigatórios antes de integração. Não declarar funcionamento integral em dispositivos sem testar instalação, reinício, autenticação, preservação de dados e atualização de cada serviço.
