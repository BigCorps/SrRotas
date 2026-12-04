## Candidata vc115 / 0.33.38-field
- Integra captura original aprovada no PR #23 sobre vc114; preserva Reader/OCR/HUD e políticas. Gates aprovados no código 5f58704: 823 testes por variante, zero falhas, 66 capturas nativas; APK padrão assinado com certificado estável e identidade/SHA conferidos. Artefato privado 14134151948. Homologação física pendente.

## 0.33.39-field / 116 — gate de homologação

- Reinício coordenado pelo lock nativo, marcador atômico e verificação de novo boot.
- Releitura durante jornada separada como experimento desativado por padrão, com aviso de limitação e preferência pelo Reader.
- Workflow manual verifica SHA, identidade e certificado da vc115 e entrega somente o APK operacional em envelope criptografado para o destinatário.

## Integração vc115 — segunda rodada do relatório de campo #32

- Coordena posse do OCR por tarefa entre M1, R3, releitura e caminhos auxiliares. O prazo da UI e a autorização de início não liberam tarefas nativas.
- Persiste progresso redigido do R3, disponibiliza conferência de quadros autorizados sem oferta e verifica novas capturas privadas M1 por hash de origem.
- Compartilha orientação por recorte entre IA e Estatísticas. Ajusta a largura e as ações de rota nos três modos do HUD.

## Integração vc115 — relatório de campo #32

- Consolida os PRs #33 a #38 sobre a IA conversacional do PR #30.
- IA exibe “O que falta para obter essa informação?” em respostas insuficientes e reutiliza a evidência da consulta. Estatísticas identificam cobertura incompleta de tarifas quando o recorte a comprova.
- Configurações agrupam ações do motorista e mantêm laboratório, demonstração e diagnóstico acessíveis. A janela flutuante oferece Normal, Compacto e Amplo, com compatibilidade para preferências anteriores.


## 2026-11-14 — PR #23: snapshot verificado antes de exibir a captura
- Elimina reabertura do caminho após verificar integridade: bounds e pixels decodificados do mesmo snapshot privado, SHA reconferido, até 8 MiB, descarte imediato após decode.
- Sem cópia em disco, alteração de captura/consentimento/retencão/Reader/OCR/HUD. Bitmap limitado e lifecycle preservados; CI 43644013007 / 1bbe660 aprovada: 91 testes passaram e um lab-only ignorado, incluindo decoder nativo para substituição, deleção, integridade e memória.

## 2026-11-14 — Issue #21: Histórico explica e consulta captura original
- Ação por ID exato para ofertas; viewer assíncrono com SHA-256 existente, motivos de ausência e proteção da imagem. Sem associar por horário/valor ou alterar Reader/OCR/HUD.
- M1 legado sem digest de origem e digitalização Uber sem quadro vinculado recebem explicações honestas; nenhuma retenção nova ou captura retrospectiva.
- Branch independente do PR #19; versão/assinatura preservadas. CI 43640985108 no código 6f43cff: Kotlin/guards, 86 testes aprovados e um ignorado, zero falhas/erros. Campo e revisão antes de eventual APK release padrão.

## 2026-11-14 — vc114 / 0.33.37-field: integração privada de homologação (issue #18)
- Une PR #13 (recuperação R3/M1/overlay/jornada), #14 (card do Histórico selecionável com borda azul) e #17 (Radar duas abas), sem refazer lógica aprovada.
- Shell combinado conferido contra ambas as origens; conflitos documentais preservam as três entregas. Critérios de corrida confirmada, MediaProjection novo, OCR exclusivo, revisão humana e cache mantidos.
- Release padrão com certificado estável obrigatório, metadados e SHA-256; regressões operacional/R3-Lab e QA nativa antes do artifact privado. Roteiro SM-X626B em docs/qa. Sem merge main, deploy ou Play Store; campo pendente.
- CI final `43535086520` / código `ecd64ee`: 808 testes aprovados e dois ignorados em cada variante, 66 capturas nativas, release padrão assinado/identidade/hash conferidos. Artifact privado `14089288516`, documentação de verificação e roteiro completos; revisão cruzada e campo ainda pendentes.

## 2026-11-13 — Issue #10 (branch, sem versão de campo) — jornada nunca fica sem leitor em silêncio
- Saúde do leitor avaliada fora do R3 (heartbeat persistido + máquina de estados); aviso "jornada sem leitor" e botão "Recuperar leitor desta jornada" no Agora.
- Recuperação com M1 na mesma jornada por nova autorização, desligando o R3 antes (nunca dois OCRs); OCR travado agora aciona o fallback; trocar o modo não apaga o fallback da jornada aberta.
- Janela flutuante e HUD de oferta removidos pelo sistema voltam sozinhos (sem duplicar); diagnóstico `reader_health_113` sem dados privados.
## 2026-11-13 — Histórico: cards tocáveis na conferência (branch; ainda sem APK)
- Seleção pelo próprio card, com borda azul; removido botão interno e preservada a confirmação humana.
- Testes de interação atualizados; nenhum OCR/Reader, Radar, versão ou assinatura alterado. Compilação e homologação pendentes.
## 2026-11-14 — PR #17: fidelidade visual da revisão
- Seletor azul-claro, categorias com quadrados coloridos/ícones brancos e pills, hierarquia e rodapé dos cards, títulos e indicadores contextuais verificáveis.
- Diagnóstico conectado ao fluxo existente; preferência manual de aba e rollback estritamente visual, independentes do runtime/assistente.
- Cards do tablet medidos pelo conteúdo, com rodapés alinhados, e captura do rodapé sem animação de rolagem. QA ampliada para 60 capturas e seis eventos/seis POIs variados exclusivamente em testes; sem backend, coletor, Reader/Histórico, versão, merge ou publicação. CI final `8bd5835`: Kotlin/guard, 783 testes aprovados e dois ignorados, 60 capturas; nove PNGs e comparação dos dez pontos versionados.

## 2026-11-13 — Radar Android: duas abas (branch isolada)
- Nova superfície visual com Próximas do destino e Eventos em geral, cards compactos responsivos, distâncias com referência e Maps externo; cabeçalho/rodapé/temas preservados.
- Leitores existentes, cache por referência regional, destino confirmado com ETA fresca e invalidação de callbacks obsoletos; sem dados fictícios, backend ou Reader/Histórico alterados.
- Rollback visual local preservado sem ativar runtime/assistente. CI Android/Kotlin/JVM/guard aprovado no código 6360a71 e 44 capturas nativas; quatro prévias versionadas. Sem APK, aprovação visual final ou homologação física.

## 2026-11-11 — 0.33.35-field / vc112 — R3 como Reader principal, M1 de reserva
- Leitura de ofertas por Acessibilidade (R3) como padrão para quem aceita o aviso e ativa o serviço (Android 11+), sem MediaProjection; M1 continua como reserva e como padrão para os demais.
- Fallback automático para o M1 (com autorização do motorista) quando a captura R3 falha; "M1 forçado" para voltar ao leitor anterior sem reinstalar.
- Ofertas R3 passam pelo mesmo caminho oficial do M1 (integridade, admissão, HUD, notificações, histórico); "Ver captura original" no Histórico com a imagem exata da oferta gravada.
- Interpretação revisada com OCR real: "min" colado no km, vírgula perdida rejeitada com motivo, velocidade impossível barrada, linhas visuais partidas unidas.

## 2026-11-05 — 0.33.34-field / vc111 — Histórico Uber por geometria, releitura na jornada e Conferência
- Histórico Uber: horário da coluna direita ligado ao card, cauda do card cortado completada pelo quadro seguinte só com evidência compartilhada, rótulos do mapa fora de busca/destino, duplicatas unidas pelo horário.
- Conferência: totais originais preservados, estados distintos (capturados/incompletos/selecionados/importados/corridas confirmadas), incompletos sem pré-seleção, "Ver ofertas capturadas" → Digitalizados, cards compactos e pílulas responsivas; avisos "… capturada" com limite de frequência.
- Releitura de imagem durante a jornada, entre corridas, por janela curta coordenada com o Reader oficial (sem segunda captura nem OCR simultâneo); imagem pendente quando não é seguro.
- Reader: evidência por amostra dos descartes (números LEGS, cards × quadros, Reader2 × M1) sem mudar regras; Reader2 continua shadow.

## 2026-11-05 — Revisão final Radar V2 (branch isolada, sem deploy/migração)
- Descontinuado o console `/radar-admin` que solicitava o segredo no navegador; URL passa a redirecionar 308 para `/admin/radar` com sessão administrativa.
- Falha de auditoria HTTP após ingestão confirmada preserva recibo e HTTP 200, com aviso/incident_id e retry idempotente do mesmo lote. Falhas sem commit confirmado retornam 503 controlado.
- Testes reais de falha após commit em eventos/POIs, recuperação, rastreabilidade, último acesso, cliente legado e fluxo interno; contratos e continuidade atualizados. Sem Android ou scraper.

## 2026-11-05 — Complemento Radar V2 (homologado isoladamente; revisão/deploy pendentes)
- Reaproveita a implementação vc110 publicada durante o trabalho, sem duplicar credenciais, endpoints ou tabelas de publicação.
- Rate limit e ingestão/revisão transacionais, validade e rotação, hash de execução, histórico append-only, isolamento e decisões/cancelamentos persistentes; sem fallback de aprovação.
- Admin existente com validade, despublicação, motivo/versão obrigatórios, histórico e métricas por execução. Contrato V2 e contenção sem apagar histórico.
- Testes PostgreSQL/PostgREST/Chromium e regressões backend; nenhum arquivo Android ou dado canônico reprocessado.

## 2026-11-05 — 0.33.33-field / vc110 — Instrumentação do Reader, Histórico concluído e releitura
- Linha do tempo por sessão da captura (marcos, durações, motivos de descarte, cobertura de busca/destino) e teste com amostra conhecida de ofertas.
- Histórico não mostra mais célula geográfica como endereço; Histórico › Digitalizados; resumo "Digitalização concluída".
- Releitura com card aprovado, Conferir/Completar e confirmação de corrida canônica, idempotente e reversível; sem "Processando" indefinido.
- Radar backend: credenciais individuais para coletores externos (hash, escopos, fontes, limites, rotação/revogação, auditoria), recepção pendente de aprovação, cancelamento pegajoso, reconcile sem publicar lugares, Admin Web `/admin/radar` e contrato `RADAR-COLLECTOR-API-v1`.

## 2026-11-03 — 0.33.32-field / vc109 — Integridade do Reader, releitura, Histórico e Radar
- Busca e destino associados pelo papel de cada linha de geometria (total × busca × viagem); sem inversões nem texto do mapa no replay do OCR real; ofertas sem contexto do caminho de fallback ganham busca/destino do próprio card.
- Diagnóstico de ofertas perdidas por etapa (só códigos) e inclusão do botão de ação abaixo do raio em cards altos do tablet.
- Releitura da galeria com estados explícitos e trilha persistente para o campo; Conferência do Histórico em tela própria; Radar com oportunidades e eventos da região sem corrida, lugares marcados e motivos claros.
- Contrato de integração do coletor externo de eventos (documentação).

## 2026-10-29 — 0.33.31-field / vc108 — Captura e confiabilidade dos dados
- Destino nos cards Uber `min • km`: o total do cabeçalho deixou de ser âncora de endereço; rota combinada e Maps para o destino voltam a ter destino.
- Releitura da galeria: ML Kit inicializado no processo `:rescan` e bloqueio de jornada atualizado; estados finais claros e complemento confirmado de busca/destino ausentes com histórico auditável.
- Histórico Uber pela leitura oficial já ativa (sem nova autorização), com dedup entre quadros/leituras e cobertura versus resumo.
- Recuperação pós-jornada de corridas sem confirmação (confirmar/rejeitar/desfazer), sem somar o resumo às tarifas.

## 2026-10-29 — 0.33.30-field / vc107 — Estatísticas 2 colunas, cabeçalho canônico, Radar sem mapa interno
- Estatísticas: 2 colunas sempre que o conteúdo cabe na metade da largura medida; cards compactam (valores ≥ 14sp × fonte, centavos e "!" preservados) antes de cair para 1 coluna. Largura/breakpoint reais exibidos em "Fonte dos dados". Rótulos quebram linha em vez de reticências; Explorar sem rótulos cortados.
- Cabeçalho `SrAppHeader023` canônico restaurado em todas as telas, com o controle de tema como única adição.
- Radar: removidos MapLibre e o mapa embutido; aba Resumo e botão "Ver no Google Maps" externo (coordenadas, fallback endereço/navegador). Reader inalterado.

## 2026-10-28 — 0.33.29-field / vc106 — Reader P1 + grade responsiva
- Cards Uber `min • km`: total do cabeçalho não é mais tomado como busca; busca/viagem só com evidência estrutural, senão indisponível. Bônus incluído não somado; mapa/ETA/promoção não contaminam; "Tenho interesse" reconhecido.
- Estatísticas: colunas pela largura medida do contêiner; sem novas consultas ao redimensionar.

## 2026-10-28 — 0.33.28-field / vc105 — Estatísticas fiéis aos quatro mocks
- Visão rápida compacta (2×4 + faixa única de pendências), Relatório de tarifas de corridas concluídas com gráfico diário, Biblioteca de relatórios e Cruzar métricas, todos nativos e com destinos reais.
- Novo GET somente leitura `/api/v1/statistics/series` (séries diárias canônicas; lacuna ≠ zero; ofertas separadas de receita).
- Valores monetários sem quebra; gráficos sempre visíveis com estados de carregamento/sem dados. Homologação física pendente.

## 2026-10-24 — 0.33.27-field / vc104 — Estatísticas Etapa 1
- Preparação de homologação da Etapa 1 aprovada pelo coordenador, preservando os commits existentes e as correções A–F.
- Banner sem dupla contagem de indisponível/parcial; disponibilidade limitada aos sete indicadores principais.
- Sem alterações de cálculo, backend, banco ou módulos protegidos. Campo e leitura autenticada real pendentes.

## 2026-10-24 — Correções da auditoria de Estatísticas (local)
- HTTP 402 separado de falha do serviço; avisos com ações somente quando sustentadas por autorização/evidência existente.
- Tema compacto no cabeçalho oficial de Estatísticas; cards com destinos reais ou fonte/limitações; carregamento, pendências e textos de fontes revisados.
- Sem alteração de cálculos, contratos financeiros, backend/banco, módulos protegidos, versão ou APK; revisão final pendente.

## 2026-10-24 — Estatísticas Android Etapa 1 (local, revisão pendente)
- Visão rápida nativa reorganizada com identidade oficial, período rolável, sete KPIs canônicos, avisos e fontes de evidência; ofertas observadas seguem separadas.
- Leitura GET isolada do snapshot com autenticação existente, validação do contrato e igualdade exata do intervalo; sem novos cálculos ou alterações de backend/banco.
- Sem publicação, mudança de versão ou APK nesta etapa de revisão.

### 23/10/2026 — MAIN vc103: corrigida divergência entre Estatísticas Web e Android
- Tela nativa antes continuava em `HistoryPanel` antigo; agora recebe home "Seu desempenho", cartões com semântica conservadora, filtros e acesso via handoff autenticado ao relatório canônico Web. Sem somar ofertas como ganhos. Halo verde corrigido para aparecer também sem corrida ativa. APK novo 0.33.26-field/vc103, QA físico pendente.

### 23/10/2026 — Integração na main (solicitação do proprietário)
- Preservado o hotfix de segurança de 20/10: POST de conciliação autenticado permanece 423, GET de leitura intacto, teste de contrato de segurança mantido. Integração do Web Estatísticas e Android vc102 sem migration/alteração de schema.

### 23/10/2026 — Field vc102: revisão de tempos, galeria e HUD (QA pendente)
- Endurecida aceitação de ofertas OCR cuja geometria conflita com R$/km anunciado; corrigida revisão de prints isolando OCR em :rescan e mostrando prévia recalculada; ícone de duas fotos, menus Jornada/Histórico, halo no HUD. Sem fórmulas alteradas ou sobrescritas do histórico.

### 23/10/2026 — Estatísticas: padrão visual "Seu desempenho" (QA pendente)
- UI de Estatísticas reorganizada conforme mockup: cartões com iconografia, menu de períodos e áreas, alerta de cobertura, bloco de ofertas/atividade e comparações. API adiciona projeção tipada reutilizável `performance-snapshot-v1` com semântica/fonte/amostra/período/cobertura, alimentada pelo motor analítico existente; qualidade usa OFFER_QUALITY com amostra mínima. Nenhum dado ilustrativo, migração ou cálculo financeiro novo.

### 20/10/2026 — Android 0.33.24-field/vc101 — mapa estável em refresh e aviso de ETA (branch isolada)
- Reutiliza MapLibre quando o usuário atualiza o mesmo destino, evitando liberação/recriação desnecessária; trocas de destino e DEMO permanecem isoladas. Explica ETA expirada/inválida sem criar previsões artificiais nem liberar Assistente; testes regressivos e novo workflow de APK de campo isolado. CI de campo aprovado no run `39508735790`, commit APK `e24f71e`; faltam campo e revisão independente.

### 20/10/2026 — Filtro de candidatas e tradução segura de conflito futuro
- Leitor GET agora filtra ofertas fora de elegibilidade e já confirmadas; UI sinaliza exclusões. Classificador puro prepara PostgreSQL 23505 → HTTP 409 apenas para rota futura; POST atual permanece 423. Especificação auditável continua pendente. Sem migration, Android ou main.

### 20/10/2026 — Revisão de contrato: plataforma, tempo e preflight seguros
- Contrato SQL não executado reforça o gate de correspondência: oferta Uber com horário válido e janela ±75min no banco; impede index existente com definição silenciosamente divergente, decisões duplicadas e overload antiga. Documentadas 23505→409, ausência de ledger imutável e correção auditável. Novos testes estáticos, sem executar migration nem liberar POST.

### 20/10/2026 — Contrato de Conciliação ledger-only (revisão, não executado)
- Desenho de transação reduzido a decisão humana sem writes em outcomes/importações nem valores financeiros. Índice único parcial, locks e guardas para identidade/horários; teste estático do contrato, não teste PostgreSQL. Nenhuma migration ou ativação; POST segue bloqueado.

### 20/10/2026 — Bloqueio explícito da confirmação insegura (somente branch)
- `POST /api/v1/reconciliation` falha fechado com HTTP 423 após autenticação e verificação de acesso. Cadeia anterior de múltiplos writes sem transação retirada do código; GET de revisão e preview continuam. Auditoria Supabase apenas SELECT revelou 7 ofertas reutilizadas por pistas legadas não homologadas. Especificação SQL transacional e unicidade preparada fora das migrations, pendente revisão/autorização. Sem alteração no banco/Android/main.

### 20/10/2026 — Prévia manual de correspondências sem escrita
- Na aba Corridas, revisão sob demanda de registros pendentes: leitura de opções sugeridas, evidências, horários faltantes/futuros e simulação local de uma candidata ou de "sem correspondência". Sem POST e sem aprovação automática. Confirmação real aguarda hardening de unicidade, revisão financeira cruzada e sessão de QA.

### 20/10/2026 — Resumo somente-leitura da Conciliação Uber
- Aba Corridas exibe, sob ação explícita, contadores globais de histórico e revisão humana com alertas de horário ausente/futuro. Novo caminho agregado GET `summary_only=1`, autorizado como a API de conciliação, não lê detalhes pessoais ou valores e não altera POST, histórico ou confirmação. Somente Preview e testes; sem Android/migration.

### 20/10/2026 — Transparência de cobertura nas Estatísticas (branch isolada)
- Corrigida ambiguidade entre percentual de cobertura na amostra e estado completo/parcial do período. Indicadores por hora/km ausentes agora explicam as limitações concretas já fornecidas pelo backend. Testes de regras e apresentação; sem alterações financeiras ou Android.

### 20/10/2026 — Clareza financeira: tarifas ofertadas ≠ recebimento final
- Adequação textual dos indicadores e respostas ao dado existente: `ride_offers.fare` é tarifa da oferta vinculada a corrida concluída, sem verificação do recebimento final. Não chamar mais essa soma de faturamento confirmado. Nenhuma alteração em fórmulas, bases, consentimentos, Android ou migrações. Testes regressivos do texto e da resposta.

### 20/10/2026 — Pré-homologação financeira: bloqueio de ranking e resultado/hora sem cobertura total
- Auditoria com agregados de produção, exclusivamente de leitura, confirmou baixa cobertura de odômetro. Ranking de melhor jornada exige todas as tarifas conhecidas e fonte completa; resultado estimado/hora depende de horas encerradas, tarifas e distância integralmente cobertas. Testes e Preview isolados; sem alteração de fórmulas ou dados históricos.

### 20/10/2026 — Conciliação: não promover tarifa ausente a R$ 0 (integração isolada)
- Corrigida conversão de `null`/vazio em `0` no leitor realizado: tarifa ausente não conta como tarifa conciliada. Zero explícito continua válido; importações de sessão ausentes permanecem nulas. Testes dedicados, sem migrations ou Android. Revisão independente necessária antes do merge.

### 20/10/2026 — Produtividade visível e estados honestos (integração isolada)
- KPIs dedicados na aba Produtividade, consistência de cobertura com jornada aberta/odômetro ausente e recarregamento após erro; testes contratuais de proteção da apresentação. Sem mudanças Android ou emissão de APK.

### 20/10/2026 — Proteção de cobertura financeira e redução de CI redundante (branch de integração)
- Leitores existentes de jornada possuem limite de 150 jornadas e janela de 90 dias; indicadores de receita por hora/km agora falham fechados quando cobertura integral do recorte não é comprovada, com testes de borda.
- Resultados estimados parciais deixam de aparecer como KPI consolidado e são claramente rotulados no relatório; fontes, cálculos de base e Android preservados.
- Desativado somente o evento push do workflow Radar na branch de integração; testes Radar continuam no workflow focado e via PR ou demais branches.

### 20/10/2026 — Integração vc100 + Estatísticas (isolada, não publicada)
- Novo branch de integração derivado do baseline vc100; preserva todo o Android/Reader/Radar e adiciona somente UI/API/métricas de Estatísticas, testes e automação direcionada.
- Evidência antes de taxas de faturamento/km/hora, com resultado estimado distinto de faturamento confirmado; informações de amostra e limites permanecem acessíveis. Sem deploy de produção ou merge.
- Validação focada e Preview único antes de revisão visual, sem APK desnecessário; pendentes homologação com motorista e reconciliação final autorizada.

### Em desenvolvimento — vc100 após campo 15/10/2026 (não publicado)
- Backend (POIs): importação concorrente não pode sobrescrever aprovação humana; colisões de identidade são resolvidas com consulta exata. Teste de contrato incluído; execução completa de `test:radar` ainda em validação.
- Android 0.33.23-field / versionCode 100 isolado da vc99.
- Radar: aba Áreas compacta, mapa de 490dp em idle/loading/erro com última localização autorizada ou último destino verificado apenas em memória; sem inventar coordenadas e sem alterar os arquivos congelados MapLibre/Reader.
- HUD: discreta borda de estado operacional com descrição acessível.
- Assistente: reidratação do loop e lembrete conservador de corrida ainda ativa, apenas com confirmação manual; o bug de oportunidade contextual permanece em investigação.
- Oportunidades: API administrativa com dry-run, ingestão de POIs inativos, revisão humana e proteção de registros aprovados.
- Ainda requer CI, revisão independente, QA Android 16 e interface administrativa; main intacta.

### Em desenvolvimento — feedback 14/10/2026 (próximo Field)
- Candidato vc99: Android `0.33.22-field` / versionCode 99 em branch isolada; APK/CI ainda não executados.
- Observabilidade do Assistente: quando a ETA está expirada, o runtime em R4 registra bloqueio temporal de maneira deduplicada antes de qualquer HTTP, sem relaxar o requisito de destino/ETA válidos. A ausência do balão permanece aberta.
- Digitalização da jornada/histórico: Activity usa `AppTheme` com superfície de autorização, substituindo fundo translúcido sem alterar serviço e parser. Homologação física ainda necessária.
- Foto/Rescan: fluxo visual enxuto, galeria em destaque, preview e confirmação manual, detalhes/rollback sob opção técnica. Gate de OCR isolado preservado.
- Limpeza inicial de microtextos Alpha em SettingsHub e AiMcpPanel; sem ocultar aviso de segurança M2.

- Modal de encerramento: dois entrypoints compartilham estilo Salvar e encerrar (verde), Cancelar (vermelho), Ignorar (cinza). Sem alterar a persistência de odômetro ou os callbacks de encerramento.
- Abas Mapa / Oportunidades / Áreas de interesse sempre visíveis no Radar, com estados vazios honestos e nenhum evento fabricado. Controles técnicos Field e rollback acessíveis apenas por toggle compacto de diagnóstico. Branch isolada da vc98 de campo; CI, revisão e homologação pendentes.
- Log de campo registra etapa `RADAR_SPEC_BLOCKED: context_missing`, portanto assistente sem janela segue em investigação e não houve relaxamento dos gates.

### Em desenvolvimento — FIELD vc98 / 13-10-2026 (não publicado)
- Correção de diagnóstico pós-M1/B1: allowlist do trace aceita `stale_destination` e `stale_destination_recovery` como motivos explícitos, sem gravar endereços ou coordenadas; novos contratos garantem que não caiam em `unknown`.
- Pós-revisão M1/B1: recuperação de painel com destino/ETA atualizado no mesmo ride, inclusive loading/aba Eventos; verificação visível de 20s e botão manual de retry. Assistente oculta banner não visível/timeout sem consumir cooldown; checa flags e resultado no onShown. Não altera Reader/mapa/backend; CI desse commit ainda não executado.
- Review de overlay após CI verde 38453671583: callback `assistant_shown`/cooldown movido do attach para primeiro pre-draw com card medido e visível; telemetria deixa de contar avisos nunca desenhados. Novo build do renderer será necessário antes do campo.
- Correção pós-CI #38447877616: 567 testes JVM, 6 falhas em contratos legados de strings/HUD/identidade de destino. Atualizados 4 arquivos de testes (6 casos) para exigir a semântica vc98, sem relaxar checagens de anti-stale, sem alterar código Android de produção nem workflow. CI deve ser repetido. 
- Gate pré-APK vc98: corrige baseline congelada do MediaProjection Service no guard (vc97, não vc92) e adiciona teste JVM que confere 35 fontes congeladas por SHA em Actions, sem editar captura, Reader, MapLibre ou workflow.
- Guard vc98 agora exige assinatura por status da corrida e separação do check de relatórios, além de script histórico preservado. O workflow atual não executa esse guard automaticamente e precisa de invocação manual com histórico Git antes da homologação.
- Assistente STRONG agora passa pelo mesmo gate de identidade da corrida/destino antes de produzir decisão/telemetria de elegibilidade.
- Painel Radar aberto também rejeita callback e render atrasados quando a mesma corrida tem ETA ou destino revisados, sem tocar no mapa congelado.
- Radar verifica a identidade completa do destino (ID da corrida, ETA, coordenadas e rótulo), descartando callbacks HTTP e cliques de sugestões antigas após revisão na mesma corrida.
- Banner de sugestão real agora desaparece no ETA (mesmo se a duração configurada permitir tempo maior), com teste JVM; DEMO não é afetada. O acesso manual ao Radar permanece disponível.
- Gate de ETA para impedir nova sugestão contextual depois da chegada estimada, sem encerrar corrida e sem bloquear Radar manual.
- Limpeza inicial de Agora, controles do HUD e Foto / Rescan, preservando Reader. Interface full-bleed/abas pendente.
- Branch isolada; testes Android/guards completos e revisão independente ainda pendentes.

# Changelog

## 2026-11-11 — 0.33.36-field / vc113 — Correção da seleção R3
- Verificação única, pelo serviço exato do aplicativo principal, sem aceitar o R3-Lab como habilitação.
- Seleção R3 explícita sem fallback silencioso para MediaProjection; usuário legado continua no M1.
- Agora disponibiliza Iniciar R3 e Iniciar pelo M1 por jornada; botão Voltar nas telas R3/evidências.
- Sem alterações em OCR, integridade, HUD, histórico e backend.
 — Sr. Rotas

### vc98 em desenvolvimento — correções pós-revisão independente (13/10/2026)
- Broadcasts de captura deixam de invalidar solicitações; mudanças reais de jornada/corrida invalidam callbacks e banners. ETA vencida suspende consulta automática e não encerra corrida.
- Check de relatório independente de indicador não clicável da corrida; Agora preserva status técnico na acessibilidade, mantendo UI simples.
- Eventos validados por intervalo real, datas e confiança; detalhe selecionado acessível no Mapa e ETA reavaliada periodicamente.
- Compatibilidade de guards históricos verificada por arquivos congelados e controles cumulativos vc98. Sem compilação/homologação; sem Actions/APK/merge.

### vc98 em desenvolvimento — callbacks e aba Eventos (13/10/2026)
- Token de geração protege respostas HTTP anteriores e anexações atrasadas do Assistente durante troca/encerramento de corrida, sem modificar Reader/OCR/MapLibre ou backend.
- Aba Eventos só aparece com contexto real e janela temporal do evento presente na resposta do Radar. Mapa/Oportunidades permanecem visíveis.
- HUD: botão “Radar” em título curto; fallback de corrida sem oferta usa check acessível, sem o texto CORRIDA ATIVA. Agora evita exibir M1/2.0 até a primeira atualização do estado.
- Testes contratuais ampliados; Gradle/Android SDK, field QA, Claude e Actions continuam pendentes; nenhuma homologação declarada.


## 0.33.20-field / vc97 — End-to-end trace + rescan + compact HUD

- Pós-review vc97: precheck antes do seletor automático, modo visual/comparação manual durante jornada e lease protegida contra falhas de configuração/agendamento; liberação somente após conclusão real do OCR. Travamento nativo exige recuperação manual do processo.

- Trace local limitado e persistente por oferta/corrida separa texto/geocode, spec/ETA, HTTP/baseline/oportunidades, decisão, attach/visibilidade, toque e mapa; bitmap não comprova cartografia. Report FIELD 09/10/2026 no canônico.
- Foto / Rescan de uma imagem com preview/confirmação, índice privado somente para novas capturas, seletor somente leitura e comparação diagnóstica; sem efeitos oficiais, sincronização ou OCR concorrente. Exige processo sem OCR operacional anterior, sem jornada e M1; aplicação confirmada futura.
- Play principal abre submenu Jornada recolhível; Play/Pause/Stop/Reiniciar fresh preservados. Histórico/Mensagens/Digitalização/Bug acessíveis; controles de oferta somente na expansão.
- Reader/MediaProjection/provider/política Radar/backend/Supabase/workflows preservados. Cartografia ainda aberta; revisão Claude antes de Actions e campo.

## 0.33.19-field / vc96 — Field vc96 — Radar visible-map compatibility + HUD compact restore

- Compatibilidade cartográfica por MapLibre snapshot em ImageView, validação amostral de bitmap e fallback MapSnapshotter do mesmo OpenFreeMap Liberty; debounce, cancelamento e timeouts limitados.
- Último episódio do mapa persistido localmente no JSON diagnóstico, sem localização, nomes, bitmap ou OCR.
- HUD compacto: controles operacionais somente na expansão; currentRide ocupa card normal dentro de offerCount, sem duplicação. Reiniciar captura movido exclusivamente para Bug/Diagnóstico.
- Reader e fresh MediaProjection vc95 congelados; provider/backend/Supabase/workflows inalterados. Report vc95 e próximo bloco Offer Screenshot Review V1 registrados no canônico; replay não implementado.

## 0.33.18 Field — Field vc95 — Map render + Ride turnover + Fresh Projection Recovery — 07/10/2026
- Fallback do mapa aguarda render completo confirmado pelo MapLibre; timeout de 8 s e erros mantêm explicação visível. Diagnóstico local separa style/loading/first frame/fully rendered de map ready; provider/estilo preservados.
- Troca explícita de currentRide na jornada ACTIVE, anterior NOT_COMPLETED/replaced_by_new_ride e nova DOING_RIDE em transação. Ações operacionais acessíveis no card normal; seleção de relatório permanece separada.
- Botão HUD Reiniciar captura pede consentimento Android novo e substitui projection degradada na mesma jornada. Callbacks stale não encerram sessão nova; recovery técnico continua sem seletor automático.
- Report FIELD VC94 registrado no canônico. Semântica Reader vc92 congelada; exceção de serviço somente lifecycle/recovery. Reader 2 shadow, Controlled Hybrid OFF, single-heavy-OCR.
- Backend/Supabase/workflows intactos; revisão Claude e homologação em aparelho pendentes; sem Actions/merge.
- Pós-review vc95: rejeição fresh segura preserva sessão existente ou encerra serviço sem sessão; load 15 s/render 8 s separados e recuperáveis após render tardio; troca exige confirmação HUD em 7 s e notification antiga não substitui corrida ativa. Versão preservada.
- `versionCode 95` / `versionName 0.33.18-field`.

- Complemento vc95: consentimento válido reconhece foreground antes da validação final da jornada; jornada já encerrada remove foreground/notificação e para o serviço sem criar MediaProjection. Projection existente é preservada em fresh rejeitado; versão inalterada.

## 0.33.17 Field — Radar Contextual Field 7 / vc94 — 07/10/2026
- Corrige race onNewIntent→onResume com fila REAL/DEMO local consumida após resume e superfície anexada/visível/medida; tentativas limitadas. Agora CTA resolve spec atual num toque; HUD/Assistente/DEMO usam o mesmo fluxo.
- DEMO preservada em resume/refresh automático; respostas reais válidas antes de isShown são armazenadas e renderizadas depois, com proteção de geração/currentRide.
- Diagnóstico Field recolhível, medidas/estados de superfície persistentes em memória e contadores/errors/release de mapa fora do ring, sem conteúdo sensível.
- ETA DISCOVERY/REGION aceita -10 a +18 minutos e exporta eta_delta_seconds assinado; STRONG e metadata REGION preservados.
- vc93 provou R4/runtime/backend e entrega PendingIntent à Activity; vc94 trata navegação/lifecycle. Reader congelado em `1421f512d966101cc6bbd0dfda52cf0626a9c4dd`; Reader 2 shadow, Controlled Hybrid OFF, single-heavy-OCR.
- Nenhum auto-launch de mapa; MapLibre/OpenFreeMap/BAL e backend/Supabase/workflows preservados. Revisão Claude e homologação pendentes.
- `versionCode 94` / `versionName 0.33.17-field`.

## 0.33.16 Field — Radar Contextual Field 6 / vc93 — 07/10/2026
- Hardening pós-review sem aumentar versão: limpar host em falha de WindowManager, exigir attach de host/card antes de shown/cooldown, metadata.variant=region e diagnóstico de decisão atual separado do último signal renderizado.
- Assistente REGION para resposta bem-sucedida sem oportunidades, corrida atual e ETA 0–18 min: convite neutro “Ver região”, sem opportunityId falso e cooldown por corrida; STRONG/DISCOVERY preservados.
- Migração Field única de R3 para R4 quando UI/runtime já ativos; escolhas manuais e Rollback não reativados posteriormente. Defaults normais continuam false.
- HUD explicita região analisada sem oportunidades; mapa do destino permanece disponível com empty state. Nenhum mapa aberto automaticamente; launcher BAL existente exige toque.
- Diagnóstico de migração e geração/render/toque REGION, sem destino textual/coordenadas/OCR/screenshot no JSON.
- **READER VC92 CONGELADO**: commit funcional `1421f512d966101cc6bbd0dfda52cf0626a9c4dd`, guard byte a byte e teste JVM SHA-256; Reader 2 shadow, Controlled Hybrid OFF e single-heavy-OCR preservados.
- Backend/Supabase/ranking/radius/workflows inalterados. Revisão cruzada Claude e teste de campo pendentes; sem Actions/merge nesta tarefa.
- `versionCode 93` / `versionName 0.33.16-field`.

## 0.33.15 Field — Radar Contextual Field 5 — 06/10/2026
- Assistente em dois níveis: STRONG preserva o backend; DISCOVERY informa oportunidades disponíveis com texto neutro, ETA 0–18 min e cooldown existente.
- Nenhum mapa aberto automaticamente: runtime atualiza o HUD; abrir Radar exige toque em Ver.
- HUD mostra análise/quantidade de oportunidades vinculadas à currentRide.
- Prévia DEMO local força superfície visível, scroll ao topo, feedback Field e diagnóstico de abertura/render.
- M1 temporal single-OCR recovery: une somente dois frames Uber compatíveis em até 2 s, com tarifa única, posição/dimensões estáveis e dois pares complementares; aplica parser/contexto/Integrity Gate/admission/dedupe oficiais.
- Contadores técnicos do recovery e buckets de geometria Uber, sem conteúdo sensível no JSON.
- Reader 2 shadow; Controlled Hybrid OFF; backend/migrations/workflows e regras financeiras preservados.
- `versionCode 92` / `versionName 0.33.15-field`. Teste de campo pendente.

## 0.33.14 Field — Radar Contextual Field 4 — 06/10/2026
- Corrige crash de reentrada: cada abertura cria sua própria View de loading.
- Protege fetch UI por geração, identidade da corrida e visibilidade; respostas obsoletas, inclusive erros, não repintam a superfície.
- Diagnóstico M1 separa `candidate_no_offer` de `integrity_reject` por `blocked_offers`, preserva reason original e métricas espaciais. Eventos legados sem contagem ficam não classificados.
- Sem alteração funcional do Reader M1; Reader 2 continua shadow, Controlled Hybrid OFF; nenhum backend/migration alterado.
- `versionCode 91` / `versionName 0.33.14-field`. Homologação de campo pendente.

## 0.33.13 Field — Radar Contextual Field 3 — 05/10/2026
- Liga explicitamente cada corrida ativa à oferta escolhida pelo motorista através de **ESTOU NESSA CORRIDA**, criando `DOING_RIDE/currentRide` sem inferir aceite silenciosamente.
- Exibe **VER OPORTUNIDADES NO DESTINO** no HUD somente para a corrida ativa com destino/ETA resolvidos.
- Runtime é atualizado imediatamente após `markDoingRide` e o diagnóstico registra a cadeia oferta → spec → backend.
- Corrige o botão **Ver** do Assistente real/DEMO usando `PendingIntent` com opt-in de Background Activity Launch exigido por Android 14+/15+.
- Torna MapLibre totalmente lazy: `MapView` só existe quando o Radar é realmente renderizado e é destruído quando a superfície deixa de estar visível.
- Amplia `radar_contextual_v1` para schema diagnóstico v2 com transições, estado de abertura e lifecycle do mapa, sem exportar endereço ou coordenadas.
- Preserva Reader M1, router, UberScreenGate, UberSpatialParser, OfferParser, OfferDeduplicator, backend e migrations para isolar a regressão percebida de leitura.

### Versionamento
- `versionCode 90`
- `versionName 0.33.13-field`

## 0.33.12 Field — Radar Contextual Field 2 — 05/10/2026
- Corrige persistência indevida da Prévia DEMO ao entrar em UI/Runtime/Assistente ou atualizar a superfície operacional.
- Substitui o mini-mapa Canvas por MapLibre Native com estilo OpenFreeMap, sem API key paga.
- Mantém POIs do backend como única fonte de oportunidades; Maps/Waze são apenas navegação externa.
- Adiciona diagnóstico visual R2/R3/R4 com `currentRide.localOfferId`, fonte LocalStore/context, ETA, backend, POIs, oportunidades, elegibilidade/reason do assistente e cooldown.
- Adiciona `radar_contextual_v1` ao JSON combinado, preservando privacidade: sem endereço textual e sem coordenadas exatas.
- O limite bruto histórico de +2% do APK vira informativo porque MapLibre Native é dependência intencional; orçamento de assets próprios permanece.
- Reader/OCR/HUD/parser/dedupe/fórmulas e contratos do backend Radar não são alterados.

### Versionamento
- `versionCode 89`
- `versionName 0.33.12-field`


## Canonização documental — revisão final — 05/10/2026
- Remove manifests históricos residuais que permaneceram na raiz após a primeira canonização.
- Remove a cópia duplicada da referência visual do Radar, mantendo a referência em `docs/radar-contextual/reference/`.
- Move avisos de atribuição/licença para `docs/legal/`.
- Consolida schemas e exemplos normativos de V7 e Radar em `docs/contracts/`.
- Architecture Guard passa a impedir também manifests históricos na raiz.
- Nenhum código operacional, migration ou contrato permanente foi removido.


## Canonização documental — 03/10/2026
- `README-CONTINUIDADE.md` passa a ser a única fonte operacional de verdade.
- Adiciona `AGENTS.md` com regras de continuidade para agentes.
- Remove handoffs, QA, fases, manifests e roadmaps substituídos do branch principal.
- Preserva contratos permanentes em `docs/contracts/`.
- Git continua preservando todo o histórico removido.
- CI passa a bloquear nova documentação operacional paralela na raiz.

Este é o changelog contínuo. Arquivos `CHANGELOG-*` antigos permanecem apenas como histórico das RCs anteriores.

## 0.32.1 Field — 24/09/2026

### Reader 2.0 Consensus
- Adiciona `Reader2Consensus0321` como última camada shadow antes do Controlled Hybrid.
- Avalia somente candidatos Reader2-only core-completos.
- Exige repetição estável em frames distintos; observações separadas por menos de 450 ms são tratadas como duplicata de frame.
- Usa janela temporal de até 8 s e invalida a janela se os campos core/tarifa conflitarem.
- `consensus_ready_reader2_only` continua apenas telemetria; nenhuma oferta Reader 2 é publicada nesta build.

### Evidência 0.32.0
- JSON de campo: 242 candidatos Reader 2, 166 core-completos, 74 Reader2-only e 12 Reader2-only core-completos.
- Accumulator fundiu 182 janelas, mas recuperou 0 campos; portanto não foi usado como critério suficiente de promoção.
- Promotion-readiness pareado ao M1: 67 concordâncias e 7 divergências.
- Turbo Mais permaneceu estável: 710/710 tarifas concordantes, zero divergências.

### Capture Resilience consolidado
- O JSON registrou 4 interrupções da MediaProjection.
- Duas retomadas foram solicitadas, autorizadas e concluídas com sucesso na mesma jornada.
- O módulo passa a estado canônico CONCLUÍDO / ESTÁVEL, mantendo monitoramento de regressão.

### Roadmap
- `ROADMAP-CANONICO.md` avança para `0.32.1 Field — Reader 2 Consensus`.
- Controlled Hybrid permanece desligado e condicionado a consenso real de Reader2-only.

### Preservado
- M1 continua oficial.
- Reader 2 não grava LocalStore/backend e não controla HUD/admissão.
- Histórico, Radar, screenshots, UI e janela flutuante permanecem congelados.

### Versionamento
- `versionCode 76`
- `versionName 0.32.1-field`

## 0.32.0 Field — 23/09/2026

### Reader 2.0 Accumulator
- Adiciona `Reader2Accumulator032` sobre os candidatos independentes da 0.31.
- Combina somente campos ausentes de observações compatíveis da mesma oferta em janela curta de 4,5 s.
- Valores/labels conflitantes não sobrescrevem estado anterior.
- Estado do accumulator é somente em memória e limitado a poucas janelas.
- Reader 2 continua sem segundo OCR e sem efeito oficial.

### Promotion Readiness — somente shadow
- Candidato precisa estar core-completo, ter pelo menos 2 observações, estar sem conflito e confiança >= 0,70.
- `promotion_effect=false`: readiness não publica oferta, não altera HUD, banco, backend ou admissão.
- Diagnóstico adiciona `reader2_accumulator_032` com campos recuperados, core completado por acumulação e concordância futura com M1.

### Lifecycle / telemetria
- Runtime do Reader 2 paralelo e accumulator passa a ser resetado junto com o início da sessão Reader.
- Corrige risco de telemetria Reader 2 misturar jornadas no mesmo processo.

### Roadmap canônico
- Adiciona `ROADMAP-CANONICO.md` como fonte persistente e versionada de objetivo → módulo → estado → contrato → dependências → próximo passo.
- Architecture Guard passa a exigir roadmap e etapa canônica coerentes.

### Preservado
- M1 continua oficial.
- Reader 2 0.32 não persiste oferta oficial.
- Capture Resilience 0.31.1 permanece intacto.
- Histórico, Radar, UI, screenshots e janela flutuante não são alterados nesta build.

### Versionamento
- `versionCode 75`
- `versionName 0.32.0-field`

## 0.31.1 Field — 23/09/2026

### Capture Resilience
- Adiciona `CaptureResilience0311` para registrar interrupções e retomadas da MediaProjection sem encerrar a jornada.
- Quando a captura cai, a jornada permanece aberta e o estado passa a indicar recuperação pendente.
- `Agora` passa a exibir `Retomar captura` somente quando existe jornada M1/Comparativa aberta sem MediaProjection ativa.
- A retomada solicita novo consentimento Android e reinicia a captura dentro da mesma jornada lógica.
- Nenhum token de MediaProjection é reutilizado silenciosamente.

### Telemetria
- Diagnóstico adiciona `capture_resilience_0311`.
- Contadores: interrupções, `projection_stopped_by_system`, `service_destroyed`, pedidos/autorização/sucesso/cancelamento/falha de retomada e tempo acumulado sem captura.
- Nenhum OCR, screenshot, endereço, coordenada ou conteúdo de tela é persistido pelo módulo.

### Preservado
- Reader 2.0 paralelo 0.31 permanece shadow/parallel e não é promovido nesta build.
- M1 continua oficial.
- Histórico, Radar, fórmulas, admissão, Money Roles e persistência oficial não são alterados.
- Screenshot Storage Guard continua como próxima etapa separada.

### Versionamento
- `versionCode 74`
- `versionName 0.31.1-field`

## 0.31.0 Field — 23/09/2026

### Reader 2.0 paralelo pré-M1
- Adiciona `Reader2Parallel031` como candidate builder independente.
- O Reader 2 recebe as linhas espaciais do mesmo OCR antes de `MoneyRoleResolver030`/OfferParser decidirem se existe oferta M1.
- Pode observar e reconstruir frames que o M1 rejeita, inclusive cards longos e geometrias quebradas em linhas separadas.
- M1 continua sendo o único leitor oficial nesta build.

### Interpretação independente
- Reader 2.0 não chama `OfferParser.parse`, `UberOfferDetector.detect`, `MoneyRoleResolver030` nem o parser shadow 0.30 para formar seus candidatos.
- Possui seleção monetária própria, pareamento próprio de tempo/km e associação própria de origem/destino.
- Mantém a regressão Turbo Mais protegida: `R$ 34,15` principal + `R$ 6,57` promocional continua produzindo tarifa `34,15`.
- Dois cards legítimos no mesmo painel continuam podendo gerar dois candidatos.

### Cards longos
- O candidate builder aceita tempo e km em linhas diferentes e os associa pela proximidade espacial/ordem do card.
- O diagnóstico mede `long_card_frames`, `split_geometry_candidates`, `long_card_candidates` e `long_card_reader2_only`.
- Não há relaxamento do gate oficial M1: a nova leitura permanece shadow até evidência de campo suficiente.

### Comparação M1 × Reader 2
- Diagnóstico adiciona `reader2_parallel_031`.
- Mede `reader2_only_candidates`, `reader2_only_core_complete`, `m1_only_offers`, candidatos pareados e divergências por campo.
- Mede em quais frames o Reader 2 entrega mais campos core completos do que o M1 e vice-versa.

### Hard gates
- Mesmo OCR M1; nenhum segundo `TextRecognizer`.
- Reader 2 não grava `LocalStore`, não envia backend, não controla HUD e não influencia admissão.
- Histórico, Radar, UI, screenshots e janela flutuante permanecem congelados nesta build.

### Evidência que motivou a etapa
- Field2 confirmou Turbo Mais resolvido no shadow monetário.
- Reader 2 shadow apresentou cobertura core superior ao M1 em parte relevante da amostra, mas ainda com divergências que exigem comparação real.
- Foram observadas rejeições repetidas de cards com muito texto por ausência de pickup km/min no M1.

### Próxima etapa registrada
- `0.31.1 Field — Capture Resilience`: preservar jornada quando MediaProjection/service cair e permitir retomar captura com novo consentimento Android.

### Versionamento
- `versionCode 73`
- `versionName 0.31.0-field`

## 0.30.0 Field2 — 22/09/2026

### Core Reader / Money Roles
- Adiciona `MoneyRoleResolver030`.
- M1 deixa de tratar todo `R$` plausível como possível tarifa principal.
- Papéis: `PRIMARY_FARE`, `ADVERTISED_PER_KM`, `PROMOTION_BONUS`, `SECONDARY_MONEY`, `UNKNOWN_MONEY`.
- Turbo Mais/bônus deixam de criar fare line/card artificial.
- Proteção estrutural bloqueia segundo valor monetário na mesma coluna antes de boundary real de rota/card, mesmo se o rótulo promocional falhar no OCR.
- `UberSpatialParser0221` e `OfferSpatialIsolation0221` usam somente fare lines semanticamente válidas em contexto Uber.
- fallback Uber também parte das fare lines seguras.

### Reader 2.0 shadow
- Adiciona `Reader2MoneyShadow030`.
- Segunda interpretação de tarifa usando o mesmo OCR já existente, sem captura/OCR extra e sem persistência/HUD/backend/admissão.
- Diagnóstico adiciona `reader2_money_shadow_030_field2`.

### Regressão coberta
- `Electric / R$ 34,15 / R$/km / nota / Verificado / Turbo Mais / R$ 6,57 / rota` deve produzir tarifa oficial `34,15`.
- `6,57` permanece valor promocional e nunca origina métricas financeiras da oferta.

### Preservado
- `OfferParser` e fórmulas financeiras.
- `OfferDispatcher`, Histórico e contratos oficiais de persistência/backend.
- UI, Radar, janela flutuante e screenshots não são alterados nesta build.

### Próxima etapa registrada
- `0.30.1 Field — Screenshot Storage Guard`.

### Versionamento
- `versionCode 72`
- `versionName 0.30.0-field2`

## 0.30.0 Field — 22/09/2026

### Core Reader modular
- `OfferDispatcher` permanece no contrato existente e continua chamando `OfferAdmissionGate029`.
- `OfferAdmissionGate029` vira fachada de compatibilidade runtime para `OfferAdmissionGate030`, evitando reabrir Dispatcher/HUD/persistência.
- A 0.30 concentra a intervenção na leitura/admissão e congela Histórico, Radar, UI geral e fórmulas financeiras.

### Admissão decimal 0.30
- A identidade temporal deixa de depender de tarifa, km ou minutos.
- Conflito aproximado x10 passa a cobrir tarifa, pickup/trip/total em km e pickup/trip/total em minutos.
- Primeira leitura conflitante é retida; nenhuma correção numérica é inventada.
- Mudança decimal só pode substituir a referência depois de nova observação compatível.
- Rota/contexto estável é priorizado para evitar correlacionar duas ofertas diferentes.
- Fallback genérico sem pickup+destino continua fora da persistência oficial.

### Reader 2.0 shadow
- Ativa `Reader2Shadow030` apenas como observador.
- `UberSpatialParser0221` entrega ao shadow a mesma observação espacial já produzida pelo OCR M1.
- Não cria segundo `TextRecognizer` e não executa nova captura/OCR.
- Reader 2 não grava `LocalStore`, não chama backend, não controla HUD e não influencia admissão.
- Compara evidência por campo no mesmo frame e estabilidade temporal entre observações.
- Telemetria prioriza os cinco campos patrimoniais: horário, embarque, tempo até embarque, destino e tempo total.

### Diagnóstico
- Adiciona `offer_admission_030`.
- Adiciona `reader2_shadow_030`.
- `offer_admission_029` permanece para compatibilidade e declara `runtime_delegated_to_030=true`.

### Contrato de desenvolvimento
- Adiciona `README-PLANO-ACAO-BASE-0.30.md` com a sequência canônica até o plano mestre completo.
- Adiciona `QA-0.30.0-FIELD.md` com teste de campo obrigatório antes de avançar de etapa.
- Architecture Guard bloqueia segundo OCR/persistência no shadow e acoplamento do Core Reader ao Histórico.

### Versionamento
- `versionCode 71`
- `versionName 0.30.0-field`

## 0.29.0 Field — 21/09/2026

### M1 Reliability
- Gap semântico deixa de reiniciar o ML Kit. `resetOcrPipeline()` permanece reservado a stall/no-progress técnico e recuperação manual.
- `ShadowOfferRecovery027033` deixa de executar segundo `TextRecognizer`; pedidos antigos são suprimidos e contabilizados.
- Mantém um único OCR pesado no M1 durante a jornada.

### Admissão oficial
- Adiciona `OfferAdmissionGate029` antes de estabilização/HUD/persistência.
- Leitura normal recente pode bloquear salto decimal x10 da mesma oferta sem "corrigir" o valor por adivinhação.
- Caudas extremas aguardam segunda observação compatível em janela de 7 s.
- `platform=other` por `other-text-fallback` sem pickup+destino não entra na base oficial.
- Estado de correlação é curto, em memória e não persiste OCR/endereço/coordenadas.

### Diagnóstico
- Adiciona `offer_admission_029`.
- `shadow_recovery_027033` passa a declarar `disabled_in_029=true`, `pass_attempts=0` e `suppressed_submissions`.
- README registra a evidência de campo da 0.28 e desloca o runtime Reader 2.0 para depois da validação da 0.29.

### Reader 2.0
- Integration Map e Contract v1 são preservados como documentação.
- Nenhum Reader 2.0 é ativado nesta versão.
- Próxima etapa planejada: 0.30 fundação compilável com flags OFF; 0.31 shadow compartilhando o mesmo OCR espacial do M1.

### Versionamento
- `versionCode 70`
- `versionName 0.29.0-field`

## 0.28.0 Field — 21/09/2026

### Regressões corrigidas
- Restaura **Usar painel compacto** em Configurações → Janela flutuante.
- A compactação volta a ser aplicada pelo `JourneyBubbleController`, sem reativar polishes/watchers visuais legados.
- `Pesquisar região` volta a iniciar recolhida e abrir/recolher por toque.

### Integridade de leitura
- Adiciona `OfferIntegrityGuard028` entre interpretação e HUD/persistência.
- Rejeita geometrias com velocidade média impossível por trecho e inconsistências de soma/cálculo interno.
- O caso de campo `1,0 km` → `11 km` em 4 min fica protegido sem inventar correção de decimal.
- `OfferDispatcher` aplica o gate antes de preview/HUD, estabilização e persistência.

### Diagnóstico e testes
- `ReaderLabCombinedDiagnostic0270361` passa a exportar `offer_integrity_028`.
- Novos testes cobrem a regressão 11 km/4 min, a leitura correta 1 km/4 min, viagem longa legítima, painel compacto, pesquisa colapsável e presença do gate.

### Reader 2.0
- O módulo externo recebido **não é ativado** nesta build.
- README registra plano 0.29 para Integration Map e 0.30 para shadow/compare somente após a baseline M1 da 0.28 ser validada.

### Versionamento
- Sai a nomenclatura RC3.x para builds funcionais de campo.
- Próximas entregas seguem 0.28 → 0.29 → 0.30 → ... com `versionCode` crescente.

## 0.27.0 RC3.7 Consolidation Field — 19/09/2026

### Arquitetura
- `MainActivity` passa a usar `ConsolidatedMainActivity027037` como shell único.
- Remove do runtime a cadeia de polishes visuais acumulados entre 0.26.2 e RC3.6.1.
- Implementações visuais antigas são reduzidas a stubs de compatibilidade sem watchers/tickers.
- `README.md` passa a ser a especificação canônica do estado atual.
- CI ganha Architecture Regression Guard e orçamento de tamanho.

### Agora
- Uma única pesquisa de região.
- Remove “Visualizar Radar”.
- Remove contador “N regiões em destaque”.
- Controle de jornada tem uma única árvore visual estável.
- Pré-jornada unificado para odômetro e abastecimento/recarga.
- Agora usa rosa neon distinto de IA.

### Navegação
- Configurações e Usuário integrados diretamente ao cabeçalho.
- Barra inferior permanece funcional ao sair de Configurações.
- Rotas fixas: Estatísticas · IA · Agora · Histórico · Radar.

### Histórico
- Atualização direta quando oferta oficial é persistida e a rota está visível.
- “Fiz essa corrida” pode ser desfeito.

### M1 / M2
- M1 passa a ser o modo padrão seguro.
- Modo Comparativo: M1 oficial + M2 apenas pela árvore de Accessibility, sem segundo ML Kit concorrente.
- M2 isolado: MediaProjection não inicia; M2 usa Accessibility e pode usar OCR local sem persistir na base oficial.
- Troca de leitor é bloqueada durante jornada.
- Supervisor do M1 não executa em M2 isolado.

### Diagnóstico
- Configurações, quick action e Activity de exportação usam `ReaderLabCombinedDiagnostic0270361`.
- Evita novo JSON sem `reader_lab_0270361` / `m2_health`.

### Preservado
- Sem alteração deliberada em `OfferParser`, `OfferDeduplicator`, fórmulas financeiras ou contrato oficial da base do M1.
