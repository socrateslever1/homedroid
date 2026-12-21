# Workflows da 2.0.10 — aplicar antes do merge

O token usado para abrir o PR da 2.0.10 não tem escopo `workflow`, então as
mudanças em `.github/workflows/` não puderam ser pushadas junto. Elas estão
inteiras em `workflows-2.0.10.patch` (novos `simplecapital.yml` e
`simplecapital-stable.yml`; `build.yml`/`release.yml` ganham o pacote do
SimpleCapital; `capitalflow-stable.yml` passa a publicar a cada 15 min;
título da release sem número de edição).

Quem tiver escopo `workflow`, na branch do PR:

```sh
git apply tools/ci/workflows-2.0.10.patch
git rm -r tools/ci
git commit -am "ci(2.0.10): canais assinados e pacote SimpleCapital"
git push
```

O manifesto assinado do canal inclui `sequence` (epoch do committer do
commit upstream); o celular recusa pacote com sequência menor ou igual à
instalada (downgrade/replay), e o workflow também recusa publicar sequência
que não avance. A primeira instalação pinada já grava o piso
(`source-sequence`) a partir do commit fixado no catálogo.

Sem esse passo, o APK 2.0.10 não deve ser publicado: a loja promete o
SimpleCapital interno, cujo pacote da primeira instalação e canal assinado
dependem desses workflows. Depois de aplicar, disparar
`simplecapital-stable.yml` uma vez (workflow_dispatch) para criar a release
do canal antes do teste em aparelho.
