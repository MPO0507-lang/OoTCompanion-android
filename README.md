# OoT Companion (S24 FE)

Companheiro do **Banana Native** para o Ocarina of Time remake no Galaxy S24 FE (8 GB) e celulares parecidos.
Ele **nao roda o jogo**: o jogo roda no Banana Native. Este app:

- mede o aparelho (RAM total e livre, Android, Vulkan, armazenamento) e da um veredito e um perfil recomendado;
- tem perfis de opcoes (Performance, Economia extrema de RAM, Equilibrado, Qualidade) com as chaves reais do host (DM_*),
  gera o `env.txt` e mostra os valores para aplicar no Banana Native;
- confere pacotes de driver de GPU (.zip) antes de voce importa-los (meta.json, biblioteca ARM64, API minima, limites, SHA-256).

Os perfis sao um ponto de partida: nenhum valor foi medido no S24 FE ainda.

## Testes
`bash tests/run.sh [iteracoes]` roda os testes do nucleo (sem Android).
