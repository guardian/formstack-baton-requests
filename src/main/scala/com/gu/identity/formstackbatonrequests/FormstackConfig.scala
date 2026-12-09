package com.gu.identity.formstackbatonrequests

import com.gu.identity.formstackbatonrequests.aws.ParameterStoreClient

case class InitLambdaConfig (
  resultsBucket: String,
  resultsPath: String,
  stateMachineArn: String
)

case class FormstackAccountToken(account: Int, secret: String)

case class PerformLambdaConfig (
  resultsBucket: String,
  resultsPath: String,
  encryptionPassword: String,
  accountOneToken: FormstackAccountToken,
  bcryptSalt: String,
  submissionTableName: String,
  lastUpdatedTableName: String,
  // Form ids that Formstack is known to be unable to decrypt. Only these may be skipped when indexing.
  undecryptableFormIds: Set[String] = Set.empty
)

object FormstackConfig {

  private def getEnvironmentVariable(env: String): Option[String] =
    Option(System.getenv(env))

  private def secureStringFromStore(pathEnvVariable: String): Option[String] = {
    getEnvironmentVariable(pathEnvVariable).flatMap(ParameterStoreClient.readSecureString)
  }

  // Optional comma-separated list of form ids stored in Parameter Store. If unset or unreadable, no form is skippable.
  private def undecryptableFormIds: Set[String] =
    secureStringFromStore("UNDECRYPTABLE_FORM_IDS_PATH")
      .map(parseFormIds)
      .getOrElse(Set.empty)

  private def parseFormIds(value: String): Set[String] =
    value.split(",").map(_.trim).filter(_.nonEmpty).toSet

  def getInitHandlerConfig: InitLambdaConfig =
    (for {
      resultsBucket <- getEnvironmentVariable("RESULTS_BUCKET")
      resultsPath <- getEnvironmentVariable("RESULTS_PATH")
      stateMachineArn <- getEnvironmentVariable("STATE_MACHINE_ARN")
    } yield InitLambdaConfig(resultsBucket, resultsPath, stateMachineArn))
      .getOrElse {
        throw new RuntimeException(
          s"Unable to retrieve environment variables for Formstack Init Handler")
      }
  def getPerformHandlerConfig: PerformLambdaConfig =
    (for {
      resultsBucket <- getEnvironmentVariable("RESULTS_BUCKET")
      resultsPath <- getEnvironmentVariable("RESULTS_PATH")
      encryptionPassword <- secureStringFromStore("ENCRYPTION_PASSWORD_PATH")
      accountOneToken <- secureStringFromStore("FORMSTACK_ACCOUNT_ONE_TOKEN_PATH")
      bcryptSalt <- secureStringFromStore("BCRYPT_SALT_PATH")
      submissionsTableName <- getEnvironmentVariable("SUBMISSION_TABLE_NAME")
      lastUpdatedTableName <- getEnvironmentVariable("LAST_UPDATED_TABLE_NAME")
    } yield PerformLambdaConfig(resultsBucket, resultsPath, encryptionPassword, FormstackAccountToken(1, accountOneToken), bcryptSalt, submissionsTableName, lastUpdatedTableName, undecryptableFormIds))
      .getOrElse {
        throw new RuntimeException(
          s"Unable to retrieve environment variables for Formstack Perform SAR Handler"
        )
      }

}
