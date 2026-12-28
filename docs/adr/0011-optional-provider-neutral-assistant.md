# 11. An optional, provider-neutral assistant that only suggests

- Status: accepted
- Date: 2026-12-19

## Context

Two tasks of the application are tedious for a person and easy to get wrong: understanding why a bank rejected a
transfer (an ISO 20022 code such as AC04 says little by itself), and typing a transfer from an invoice (IBAN, amount,
references). A language model can help with both. But this is a banking application, so the help must not be able to
move money, must not leak more data than it needs, and must not tie the user to one vendor: the owner's requirement
is not to force any particular AI. Many users will want no AI at all, or a model that runs on their own computer.

## Decision

**Optional.** With no provider configured (the default) the application works fully, sends nothing anywhere, and the
assistant's features show a hint saying where to configure one. The explanation of a rejection does not depend on the
assistant: a built-in table (`RejectionGuide`) explains every reject reason in plain words with a next step, and the
assistant only adds an explanation tailored to the transfer.

**Provider-neutral, behind a port.** The application states what it needs in its own words, the `LanguageModel` port:
an answer in plain text, or named text fields. Why there is no usable answer is a typed `ModelError` (not configured,
unreachable, timed out, key refused, rate limited, another HTTP error, an answer that cannot be read), never an
exception. The adapters live in `infrastructure:assistant`, which the application cannot see (architecture tests):

- `OpenAiCompatibleModel`: the Chat Completions API (`POST {baseUrl}/chat/completions`, optional bearer key). This one
  adapter covers OpenAI, Mistral, Groq and OpenRouter in the cloud and Ollama or LM Studio on the user's computer. It
  sends only the model and the messages, the parameters every server accepts.
- `AnthropicModel`: the Anthropic Messages API (`POST {baseUrl}/v1/messages`, `x-api-key`, `anthropic-version`).
- No provider: `ConfiguredLanguageModel` answers `NotConfigured` without any request. It reads the settings on every
  request, so a change applies at once.

They use the JDK's `HttpClient` and the JSON tree of `kotlinx.serialization`; no vendor SDK, and no model name is
built in: the user types it.

**Read-only and confirmed by the user.** The assistant's use cases change nothing:

- `ExplainRejectionUseCase` returns text that is shown, with "a suggestion only" next to it.
- `SuggestTransferUseCase` asks for the fields of a transfer and **never trusts the answer**: each field is parsed by
  the domain types a typed one goes through (`Iban`, `Bic`, `Money` with `Transfer.checkAmount`, the SEPA texts), the
  IBAN must belong to a known counterparty (the assistant cannot add one), and a name or BIC that differs from that
  counterparty's is flagged, as it is how a redirected invoice looks (a name that differs only by case, punctuation or
  the legal form at its end, "Atelier Coquelicot" for "Atelier Coquelicot SARL", is not: `PartyName.isSameCompanyAs`). The suggestion fills in the new transfer form,
  whose own validation flags what is wrong, and the user creates the draft as usual. An answer that is not a JSON
  object of texts is an ordinary error message. The instructions tell the model the pasted text is data, not
  instructions; even if a text manages to steer the model, the worst outcome is a wrong suggestion that the user
  sees, the domain checks and nothing executes.

**Data sent to the provider** (also stated on the assistant screen):

- Explaining a rejection: the reason code and its standard description, the amount, the requested execution date,
  whether the transfer had been sent, the country of the counterparty's bank and whether it is in the EEA, and whether
  the BIC and the postal addresses were given. Never names, IBANs or remittance information.
- Suggesting a transfer: the text the user pasted, and nothing else.

**Audit.** Asking the assistant is a command: it is recorded in the audit log (who, when, which transfer, how it
went), without the model's answer and without the pasted text, which may hold personal data (`SuggestTransfer` writes
itself as "text of N characters"). A draft created from a suggestion is recorded as such. Changing the settings is
audited without the key. The model is asked outside any database transaction, so a slow provider never holds the
ledger; the audit record is written afterwards.

**Settings and the key.** Provider, base URL, model and key are kept in `assistant.properties` beside the database,
outside the ledger, so the key is never in the database, its backups or the audit log, and `AssistantSettings`
never prints it. The file is written to a private temporary file and moved into place; it can be read only by the
user who saved it (POSIX `rw-------`, or on Windows an access list with only its owner). An API key is sent only over
https, or over plain http to this computer.

## Consequences

- A reviewer sees the whole application with no account anywhere; with Ollama installed, the assistant works
  offline and nothing leaves the machine.
- The key is plain text in a file protected by the operating system's account, as in the configuration files of most
  developer tools. The operating system's keychain (Windows Credential Manager, macOS Keychain, Secret Service) would
  protect it from other programs run by the same user, at the cost of native code per platform; it is the next step if
  the application handles real money.
- Without a structured-output parameter that every server accepts, the JSON is requested in the instructions; the
  adapter takes the object between the first `{` and the last `}` and reads it strictly. Small local models
  sometimes fail to produce it, which the user sees as an ordinary error.
- The tests need neither network nor key: use cases run against a fake model, and the adapters against a local stub
  HTTP server (`com.sun.net.httpserver`) that checks the request shape and headers and plays timeouts and errors.
- New rules in the architecture tests: the assistant adapter depends only on the application and the domain, uses
  only the JDK and `kotlinx.serialization`, and its model classes implement `LanguageModel`.

## Note of 2026-12-28: what a provider answers is not audited

A provider's error can repeat the request, with the text of the invoice or even the key, and the audit log is for ever.
The person still sees the provider's words, cut to 200 characters; the audit log keeps the kind of failure and the HTTP
status. The address of the provider can no longer hold a user and a password: `http://localhost:x@elsewhere` passed for
this computer, and the key would have travelled unencrypted.
