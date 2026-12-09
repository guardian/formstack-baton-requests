package com.gu.identity.formstackbatonrequests.updatedynamo

import com.amazonaws.services.lambda.runtime.Context
import com.gu.identity.formstackbatonrequests.BatonModels.{Completed, Pending, UpdateDynamoRequest, UpdateDynamoResponse}
import com.gu.identity.formstackbatonrequests.aws.{DynamoClient, S3Client}
import com.gu.identity.formstackbatonrequests.services.{DynamoUpdateService, FormstackRequestService, UpdateStatus}
import com.gu.identity.formstackbatonrequests.{FormstackAccountToken, FormstackHandler, PerformLambdaConfig}
import com.typesafe.scalalogging.LazyLogging

import java.time.{LocalDateTime, ZoneOffset}

object UpdateDynamoHandler {
  val minTimeOverlapMinutes = 5L

  def apply(
             dynamoClient: DynamoClient,
             s3Client: S3Client,
             formstackClient: FormstackRequestService,
             config: PerformLambdaConfig
           ): UpdateDynamoHandler = {
    val dynamoUpdateService: DynamoUpdateService = DynamoUpdateService(formstackClient, dynamoClient, config)

    UpdateDynamoHandler(
      dynamoClient = dynamoClient,
      s3Client = s3Client,
      dynamoUpdateService = dynamoUpdateService,
      config = config,
      getCurrentTimestamp = { () => LocalDateTime.now(ZoneOffset.UTC) }
    )
  }
}

case class UpdateDynamoHandler(
  dynamoClient: DynamoClient,
  s3Client: S3Client,
  dynamoUpdateService: DynamoUpdateService,
  config: PerformLambdaConfig,
  getCurrentTimestamp: () => LocalDateTime
) extends LazyLogging with FormstackHandler[UpdateDynamoRequest, UpdateDynamoResponse]{

  def update(token: FormstackAccountToken, formPage: Int, count: Int, timeOfStart: LocalDateTime, maxUpdateSeconds: Option[Int], context: Context): Either[Throwable, UpdateStatus] = {

    dynamoClient.mostRecentTimestamp(config.lastUpdatedTableName, token.account).flatMap { lastUpdate =>
      val lastUpdateTimestamp = lastUpdate.asLocalTimestamp
      // Sync whenever the index is older than this request's start time, so submissions made earlier the same day are
      // indexed before a SAR/RER runs.
      if (lastUpdateTimestamp.isBefore(timeOfStart)) {

        val maybeMaxUpdateTime: Option[LocalDateTime] = maxUpdateSeconds.flatMap { maxSecs =>
          val maxTimestamp = lastUpdateTimestamp.plusSeconds(maxSecs)
          if (maxTimestamp.isBefore(timeOfStart)) {
            Some(maxTimestamp)
          }
          else {
            logger.info(s"ignoring maxUpdateSeconds as last update timestamp (${lastUpdate.date}) + maxUpdateSeconds ($maxSecs) is  $maxTimestamp which is after the time of execution start $timeOfStart")
            None
          }
        }

        val maxTimeUTC = maybeMaxUpdateTime.getOrElse(timeOfStart)

        logger.info(s"Updating Dynamo table with requests between ${lastUpdate.date} and $maxTimeUTC")

        // Overlap the query window to allow for Formstack's Eastern-time, second-level filtering. Re-writes are idempotent puts.
        val minTimeUTC = lastUpdateTimestamp.minusMinutes(UpdateDynamoHandler.minTimeOverlapMinutes)

        for {
          status <- dynamoUpdateService.updateSubmissionsTable(formPage, minTimeUTC, Some(maxTimeUTC), count, token, context)
          _ <- if (status.completed) {
            dynamoClient.updateMostRecentTimestamp(config.lastUpdatedTableName, token.account, maxTimeUTC)
          } else Right(())
        } yield status
      } else {
        logger.info(s"skipping dynamodb update as it was last updated at ${lastUpdate.date}, which is not before the request start time $timeOfStart")
        Right(UpdateStatus(completed = true, None, None, token))
      }
    }
  }

  override def handle(request: UpdateDynamoRequest, context: Context): Either[Throwable, UpdateDynamoResponse] = {
    val token = request.accountNumber match {
      case Some(account) if account == 1 => config.accountOneToken
      case Some(account) => throw new RuntimeException(s"Unexpected account number: $account")
      case None => throw new RuntimeException(s"Unable to retrieve account number from UpdateDynamoRequest")
    }
    val tenSecondsFromNow = getCurrentTimestamp().plusSeconds(10L)
    //the timestamp of when the step function was triggered should not be in the future
    if (request.timeOfStart.isAfter(tenSecondsFromNow)) {
      throw new RuntimeException(s"Invalid timeOfStart: ${request.timeOfStart} is in the future")
    }

    update(token, request.formPage, request.count, request.timeOfStart, request.maxUpdateSeconds, context) match {
      case Right(res) =>
        val status = if (res.completed) Completed else Pending
        Right(UpdateDynamoResponse(
          status,
          request.initiationReference,
          request.subjectEmail,
          request.dataProvider,
          res.token.account,
          res.formsPage,
          res.count,
          request.requestType,
          request.timeOfStart))
      case Left(err) =>
        s3Client.writeFailedResults(request.initiationReference, err.getMessage, request.requestType, config)
            .flatMap(_ => Left(err))
    }
  }
}
