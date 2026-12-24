# pSpawners

**Status:** BETA
**Modelo:** Plugin pago. O codigo-fonte fica visivel apenas para consulta; nao e permitido redistribuir, revender ou publicar o `.jar` sem autorizacao.

Repositorio: https://github.com/portugas20110/pSpawners

## Recursos

- Spawners de mobs com armazenamento de drops, XP, Looting e Fire Aspect.
- Interface organizada, sem vidro de fundo (`menu.filler` e `storage.filler` usam `AIR`).
- Botao `Coletar XP` sem negrito e com som de coleta.
- Botao `Vender tudo` no menu e no armazenamento.
- Integracao com os valores do `/sell` do **SKSell**: usa o preco da tabela (`PriceTable.price`) multiplicado pelo fator do jogador (`SellService.rateFor`).
- Fallback de precos por `prices.yml` e EgoMarket quando o SKSell nao esta instalado.
- Suporte a texturas de cabeca por Base64, URL, hash de textura, JSON ou prefixos `base64:`, `url:`, `hash:`, `texture:` e `skin:`.
- Suporte a glyphs de resource pack em nomes, lore, titulos e mensagens: caractere real, `\uE001`, `\u{E001}`, `\U0000E001`, `&#xE001;` ou `&#57345;`.
- Shift + quebrar o spawner derruba todos os itens armazenados no chao.
- Filtro de drops para bloquear/desbloquear materiais.
- Comandos: `/pspawners give <jogador> <mob> [quantidade]` e `/pspawners reload`.
- Permissoes: `pspawners.admin`, `pspawners.use`, `pspawners.sell`, `pspawners.break`.

## Requisitos

- Paper 1.21.x (compilado contra 1.21.11).
- Java 21.
- Vault + plugin de economia (para vender).
- SKSell 1.0.36 ou compativel (opcional, para usar os valores do `/sell`).

## Instalacao

1. Coloque `pSpawners.jar`, `Vault` e o plugin de economia na pasta `plugins/`.
2. Opcionalmente coloque o `SKSell` na pasta `plugins/`.
3. Inicie o servidor.
4. Edite `plugins/pSpawners/config.yml`, `gui.yml`, `mobs.yml` e `prices.yml`.
5. Use `/pspawners reload` ou reinicie o servidor.

## Texturas personalizadas

No `gui.yml`, use `material: PLAYER_HEAD` e preencha `texture` com um dos formatos:

```yaml
info:
  slot: 4
  material: PLAYER_HEAD
  texture: "base64:eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvLi4uIn19fQ=="
  name: "<gold>Meu Spawner</gold>"
```

Formatos aceitos:

- Base64 completo da propriedade `textures`
- `base64:<valor>`
- `hash:<hash de 64 caracteres>` ou o hash puro
- `url:https://...` ou a URL completa
- `texture:<valor>` ou `skin:<valor>`
- JSON `{"textures":{"SKIN":{"url":"https://..."}}}`

Glyphs do resource pack (Nexo/Oraxen/ItemsAdder) funcionam em `name`, `lore`, titulos e mensagens. Use o caractere real ou escapes como `\uE001`, `\u{E001}`, `\U0000E001`, `&#xE001;` e `&#57345;`. Cores hex como `&#FFD700` continuam funcionando.

## Integracao com SKSell

Quando o plugin `SKSell` esta ativo e `sell.use-sksell: true`:

- O valor de cada item e `PriceTable.price(material) * SellService.rateFor(jogador, material)`, ou seja, o preco do `/sell` com o multiplicador e bonus de permissao do jogador.
- O valor exibido no menu e no armazenamento usa a mesma regra.
- O pagamento e feito via Vault apos a confirmacao da economia.
- Se o SKSell nao estiver presente ou nao tiver preco para o item, o plugin usa `EgoMarket/cycle.yml` e depois `prices.yml`.
- Arquivos antigos de `config.yml`, `gui.yml` e `mobs.yml` nao sao migrados automaticamente; atualize-os manualmente ao trocar de versao.

## Compilacao

```bash
mvn clean package
```

O jar gerado fica em `target/pSpawners.jar`.

## Observacoes

- Versao BETA: faca backup de `plugins/pSpawners/data.yml` antes de atualizar.
- Spawners de item da versao antiga nao sao carregados.
- Nunca use `slot: -1` no `gui.yml`.
