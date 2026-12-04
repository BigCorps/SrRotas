# Geração autorizada da vc116

A integração usa o workflow manual já registrado no GitHub pelo arquivo `.github/workflows/android-field-vc101.yml`. No ref `integration/field-vc115-issue-32`, somente o job vc116 pode executar. Ele chama `field-vc116-private.yml` e exige o SHA completo revisado, igual ao HEAD selecionado no despacho. O workflow antigo de vc115 conserva seu próprio guard e certificado.

O repositório BigCorps/SrRotas é público. Um administrador deve configurar `FIELD116_RECIPIENT_CERT_PEM` com o certificado X.509 do destinatário autorizado, capaz de cifrar com CMS. O destinatário mantém a chave privada fora do GitHub. O job valida o certificado do destinatário e a capacidade de cifrar antes de compilar. As credenciais estáveis de assinatura da vc115 continuam nos Secrets existentes. Para exigir revisão também no GitHub, a aprovação do SHA e o despacho devem ser realizados pelo responsável.

Após aprovação, selecionar o ref da integração, passar o SHA revisado em `approved_sha` e executar o workflow registrado. O job testa as duas variantes, guarda as evidências sintéticas, verifica previamente o certificado da chave e cria um único `app-release.apk`. Depois valida pacote, vc116, versão, ausência de debuggable e R3-Lab, certificado/signatário e SHA-256. Envelopa o APK e os metadados em CMS AES-256-GCM. O único artefato de distribuição é `sr-rotas-field-vc116-encrypted`. A evidência sintética é um artefato separado.

O destinatário pode extrair o envelope em diretório privado com sua chave e certificado.

```sh
openssl cms -decrypt -binary -inform DER -in srrotas-field-vc116.cms \
  -recip destinatario.pem -inkey chave-privada.pem -out vc116.tar.gz
tar -xzf vc116.tar.gz
sha256sum -c app-release.apk.sha256
```

## Homologação no Android 16

1. Instalar sobre vc115 e verificar pacote, certificado, atualização e preferências. Iniciar jornada R3 e, separadamente, M1 com nova autorização Android.
2. Verificar releitura desativada na jornada e visualização de originais disponível. Ativar o experimento manualmente em jornada de teste, provocar chegada de oferta e conferir aviso no Agora e na janela flutuante. Desativar o experimento e repetir.
3. Testar novo OCR, rotação, encerramento do processo em cenário controlado e reinício do aparelho. Confirmar ausência de duas tarefas nativas, descarte de callback antigo, retomada e preservação da jornada.
4. Conferir Histórico, consentimento, retenção e hash de capturas. Usar Uber/99 em split-screen com fonte ampliada.
5. Comparar sessões prolongadas com vc115 no mesmo aparelho. Medir taxa de ofertas recuperadas, latência observada, memória e bateria. As métricas locais de arquivo não substituem essa medição.
