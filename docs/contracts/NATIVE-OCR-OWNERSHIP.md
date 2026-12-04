# Posse do OCR nativo

## Admissão e conclusão

O APK usa um lock exclusivo de arquivo privado por instalação. O processo conserva um único descritor desse inode e cada operação recebe um ticket idempotente. O ticket cobre as chamadas nativas de M1, R3 ao vivo e replay, releitura em `:rescan`, M2 isolado, importação e digitalização. R3-Lab tem outra instalação e outro sandbox. O protocolo de campo continua pedindo sessões separadas entre APK operacional e laboratório.

O slot do processo principal valida modo, jornada sem corrida ativa, digitalização e disponibilidade observada do motor. O slot é uma permissão com nonce, jornada e prazo monotônico de início. Ele não reserva o motor. O processo de releitura adquire o lock e revalida a autorização antes de entregar o bitmap ao ML Kit. O Reader pode tomar o lock entre a concessão e a tentativa da releitura. Nesse caso, a releitura espera nova oportunidade.

A tarefa devolvida pelo SDK ou a falha síncrona da submissão determina a liberação. A geração controla exclusivamente a aceitação de frames e resultados. Trocas de serviço e revogação retiram o recognizer de circulação, mas a instância e o bitmap usados continuam com a operação em voo até o callback. Fechar ou recriar a tela não libera a tarefa. Os callbacks antigos não liberam tickets novos. As verificações de permissão e de MediaProjection continuam nas entradas existentes.

## Recuperação e prioridade

O processo escreve um marcador mínimo antes de começar trabalho nativo. Encerrar o processo solta o lock do sistema, mas deixa o marcador. Sem callback, o sucessor bloqueia novas tarefas no mesmo boot, porque a conclusão remota do ML Kit não pode ser comprovada. A recuperação ocorre com conclusão observada ou novo boot comprovado pelo ID de boot do kernel, contador Android ou tempo monotônico atual menor que o início gravado. Se as fontes de boot estiverem indisponíveis, reinicie o aparelho e reabra o app logo após desbloquear, para permitir a comparação monotônica. Se o estado ainda for incerto, exporte o diagnóstico e solicite revisão técnica antes de retomar a captura. Não mate processos para tentar forçar desbloqueio. Recomeçar a captura M1 após reiniciar o aparelho exige nova autorização Android.

M1 continua amostrando sem elevar sua frequência. Em contenção ele pode manter o quadro pendente mais recente e tentar por até 2,5 s na janela local. R3 conserva um quadro pendente, substitui pelo mais recente no ritmo já existente e descarta quando a idade excede 3 s ou muda a jornada/geração. Os quadros pendentes ficam apenas em memória. Releituras aguardam intervalo ocioso e não preemptam OCR iniciado. Durante uma tarefa manual longa pode haver perda de ofertas breves ou quadros substituídos. Bloqueio de exclusão e disponibilidade contínua do reconhecimento são garantias diferentes.

A inclusão do marcador implica pequenas operações locais por tarefa. A escrita antecede a entrega ao SDK, publica um registro completo por rename atômico e sobrevive à morte do processo no mesmo boot. Arquivo de lock, marcador ativo e staging têm nomes fixos em `noBackupFilesDir`, preservados em atualização do APK. A escrita não chama fsync por quadro, pois a recuperação após perda de energia é verificada separadamente. O carimbo de ociosidade oficial usa o mesmo lock para coordenar o início experimental. A geração existente de mídia, as políticas de retenção e os algoritmos de interpretação não dependem desse marcador.

## Homologação física

1. Confirmar R3 e M1 separadamente em uma jornada ativa. Pedir releitura com OCR oficial em curso e confirmar que a fila aguarda.
2. Exercitar conclusão em menos de 12 s, acima de 12 s e acima de 60 s com controle de teste local. Fazer aparecer uma oferta em cada intervalo. Observar progresso, descarte limitado e retomada após conclusão.
3. Rotacionar, fechar a tela, trocar jornada, revogar Acessibilidade, revogar captura e testar fallback para M1. Confirmar que resultado antigo não entra na jornada nova e que a autorização M1 é fresca.
4. Encerrar controladamente o dono durante uma tarefa de teste. Confirmar estado incerto no mesmo boot e retomada após reiniciar o aparelho. Não usar jornada real para testes de travamento.
5. Medir uso de memória, latência e bateria em jornadas prolongadas. Comparar com vc115 anterior e coletar diagnósticos redigidos antes e depois de falhas.
6. Conferir modo Normal, Amplo e Compacto em tela pequena, rotação, fonte ampliada e split-screen Uber/99. Validar capturas privadas M1 novas, legado sem hash, evidências do R3 com consentimento revogado e limpeza por retenção.
