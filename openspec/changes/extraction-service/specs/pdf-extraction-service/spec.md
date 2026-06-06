## ADDED Requirements

### Requirement: Asynchronous extraction job API

O serviço Python SHALL expor `POST /extractions` que registra um job de extração, dispara o trabalho em background e responde `202` com um `jobId`; e `GET /extractions/{jobId}` que SHALL devolver o estado atual do job (`RUNNING`, `DONE` ou `FAILED`).

#### Scenario: Disparo retorna jobId imediatamente

- **WHEN** um cliente faz `POST /extractions` com um `pdfPath` válido
- **THEN** o serviço responde `202` com um `jobId` sem aguardar o término da extração

#### Scenario: Consulta de status

- **WHEN** o cliente faz `GET /extractions/{jobId}` de um job em andamento
- **THEN** o serviço responde `200` com `status: "RUNNING"`; quando concluído, `status: "DONE"` com `extractorUsed` e o caminho do `document.md`

#### Scenario: Job inexistente

- **WHEN** o cliente consulta um `jobId` que não existe
- **THEN** o serviço responde `404`

### Requirement: Marker primary with PyMuPDF fallback

Para cada job, o serviço SHALL tentar extrair com **Marker**; se o Marker falhar, SHALL cair para **PyMuPDF**. O extrator que produziu o resultado MUST ser registrado em `extractorUsed`.

#### Scenario: Marker bem-sucedido

- **WHEN** o Marker extrai o PDF sem erro
- **THEN** o resultado vem do Marker e `extractorUsed` é `marker`

#### Scenario: Fallback para PyMuPDF

- **WHEN** o Marker lança erro durante a extração
- **THEN** o serviço usa PyMuPDF, conclui o job com `status: "DONE"` e `extractorUsed` é `pymupdf`

#### Scenario: Ambos falham

- **WHEN** Marker e PyMuPDF falham para o mesmo PDF
- **THEN** o job termina com `status: "FAILED"` e a razão é registrada no `status.json`

### Requirement: GPU model warmup and serialized processing

O serviço SHALL carregar os modelos do Marker uma única vez na inicialização e reusá-los entre jobs, e SHALL serializar o processamento na GPU (no máximo um job de extração por vez) para não exceder a VRAM.

#### Scenario: Modelos reutilizados entre jobs

- **WHEN** dois jobs são processados em sequência
- **THEN** os modelos do Marker não são recarregados no segundo job

#### Scenario: Processamento serializado

- **WHEN** dois jobs são disparados concorrentemente
- **THEN** o serviço processa um de cada vez na GPU, sem rodar os dois modelos em paralelo

### Requirement: PDF path validation

O serviço SHALL aceitar o PDF por caminho em volume compartilhado e MUST validar que o caminho aponta para um arquivo existente sob o diretório de entrada permitido, rejeitando travessia de diretório.

#### Scenario: Caminho fora do diretório permitido

- **WHEN** o `pdfPath` contém travessia (`..`) ou aponta para fora do diretório de entrada permitido
- **THEN** o serviço responde `400` e nenhum job é criado

#### Scenario: Arquivo inexistente

- **WHEN** o `pdfPath` está sob o diretório permitido mas o arquivo não existe
- **THEN** o serviço responde `400` com mensagem clara
