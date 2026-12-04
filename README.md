# Saúde+

App Android simples e rápido para controlar se o medicamento foi tomado.

## Funcionalidades

- **Lista do dia**: todos os medicamentos ordenados por horário, com progresso ("2 de 4 tomados hoje").
- **Um toque para marcar**: botão **Tomei** registra o horário em que foi tomado; toque em **Tomado** para desfazer.
- **Atrasados em destaque**: horário fica vermelho quando passou e ainda não foi tomado.
- **Lembretes**: notificação no horário exato de cada medicamento, com o botão **✓ Tomei** direto na notificação. O ícone de sino no topo envia uma notificação de teste; se as notificações estiverem desativadas, aparece um aviso com o botão **Ativar**.
- **Reinício automático diário**: cada dia começa com tudo pendente; o registro dos últimos 90 dias fica salvo no aparelho.
- **Acompanhamento de medições**: botão **Registrar** → pressão (máxima/mínima/pulso), glicemia (jejum, depois de comer…), peso, humor, temperatura e saturação. Tela *Acompanhamento* com gráfico por período (7 dias a 1 ano), faixa de referência, toque no gráfico para ver cada valor, média/maior/menor, quantas fora da faixa e tendência (subindo/descendo/estável).
- **Padrões de sintomas e efeitos colaterais**: ao registrar um sintoma dá para indicar o remédio suspeito; a aba *Sintomas* mostra os mais frequentes, possíveis efeitos colaterais por remédio e quantos sintomas aconteceram no dia ou logo após esquecer uma dose.
- **Controle de estoque**: informe quantos comprimidos tem e quantos por dose; ao marcar "Tomei" o estoque diminui. O app mostra quantos dias ainda dura e avisa (notificação + faixa na tela) quando faltar 3–15 dias, para comprar ou renovar a receita a tempo. Botão **Repor** para somar uma caixa nova.
- **Avisar familiar**: menu ⋮ → *Avisar familiar*. Se a dose não for marcada em 30 min a 3 h (configurável), o app envia um SMS automático para o familiar/cuidador. Tem botão de SMS de teste.
- **Consultas e exames**: menu ⋮ → *Consultas e exames* para guardar retornos, exames e vacinas, com aviso 1 dia antes e 2 horas antes. As próximas aparecem na tela principal e no calendário (ponto azul).
- **Backup automático no Google Drive**: menu ⋮ → *Backup* → *Conectar ao Google Drive*. O app cria a pasta **"saudeplusbkp"** no Drive (se ainda não existir) e salva cópias com data (mantém as 30 mais recentes), diário ou semanal. Para restaurar (reinstalação ou celular novo), o app procura a pasta e oferece o backup mais recente — inclusive automaticamente quando é aberto vazio. Alternativas sem login: backup automático num arquivo escolhido e backup/restauração manual.
- **Atualização dentro do app**: o botão ⟳ no topo verifica se há versão nova, baixa e instala. Ao abrir, o app também avisa quando há atualização.
- Funciona offline, sem conta e sem anúncios. Dados ficam só no celular.

## Como obter o APK

Cada push na branch `main` gera o APK no GitHub Actions e publica uma release
(`v1.<número do build>`) com o arquivo `saudeplus.apk`:
https://github.com/andreitsbr/saudeplus/releases/latest

O app consulta essa release para se atualizar. Todas as versões precisam ser assinadas
com a mesma chave, guardada nos secrets do repositório (`SIGNING_KEYSTORE_BASE64` e
`SIGNING_PASSWORD`). Sem esses secrets o build funciona, mas não publica release.

## Compilar localmente

Requer Android SDK (API 35) e JDK 17+:

```bash
./gradlew assembleDebug
# APK em app/build/outputs/apk/debug/app-debug.apk
```

Também pode abrir a pasta no Android Studio e clicar em *Run*.

## Tecnologia

Kotlin + Jetpack Compose (Material 3), `SharedPreferences` para armazenamento e `AlarmManager` para os lembretes. Android 8.0+ (minSdk 26).

## Configurar o login do Google Drive (uma vez)

O backup no Drive usa a API oficial do Google Drive com permissão `drive.file`
(o app só vê os arquivos que ele mesmo criou). É preciso registrar o app no Google Cloud:

1. Em https://console.cloud.google.com crie um projeto (ex.: "Saude Plus").
2. *APIs e serviços → Biblioteca* → ative a **Google Drive API**.
3. *Tela de consentimento OAuth*: tipo **Externo**, nome "Saúde+", seu e-mail; em *Escopos* adicione
   `.../auth/drive.file`; publique o app (**Em produção**) — `drive.file` não exige verificação do Google.
4. *Credenciais → Criar credenciais → ID do cliente OAuth → Android*:
   - Nome do pacote: `com.saudeplus.app`
   - Impressão digital SHA-1: a da chave de assinatura do app (secret `SIGNING_KEYSTORE_BASE64`).
     Obtenha com `keytool -list -v -keystore saudeplus.jks -alias saudeplus`.

Sem a chave de assinatura fixa (secrets configurados), cada build tem outra SHA-1 e o login no Drive não funciona.
