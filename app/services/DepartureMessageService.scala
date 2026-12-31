/*
 * Copyright 2023 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package services

import cats.data.OptionT
import config.Constants.AdditionalDeclarationType.*
import connectors.DepartureMovementConnector
import generated.*
import models.departure.MessageType.*
import models.departure.{MessageMetaData, MessageType}
import models.{LocalReferenceNumber, MessageStatus, RichCC013CType}
import play.api.Logging
import scalaxb.XMLFormat
import uk.gov.hmrc.http.HeaderCarrier

import java.time.LocalDateTime
import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class DepartureMessageService @Inject() (departureMovementConnector: DepartureMovementConnector) extends Logging {

  private def getMessages(
      departureId: String
  )(implicit ec: ExecutionContext, hc: HeaderCarrier): Future[List[MessageMetaData]] = {
    implicit val ordering: Ordering[MessageMetaData] = Ordering.by[MessageMetaData, LocalDateTime](_.received).reverse
    departureMovementConnector
      .getMessages(departureId)
      .map {
        _.messages
          .filterNot(_.status == MessageStatus.Failed)
          .sorted
      }
  }

  private def getMessageMetaData(
      departureId: String,
      messageTypes: MessageType*
  )(implicit ec: ExecutionContext, hc: HeaderCarrier): Future[Option[MessageMetaData]] =
    getMessages(departureId).map {
      _.find(message => messageTypes.contains(message.messageType))
    }

  def getIE170(departureId: String)(implicit ec: ExecutionContext, hc: HeaderCarrier): Future[Option[CC170CType]] =
    (for {
      messageMetaData <- OptionT(getMessageMetaData(departureId, PresentationForThePreLodgedDeclaration))
      message         <- OptionT.liftF(getMessage[CC170CType](departureId, messageMetaData.id))
    } yield message).value

  def getDepartureData(
      departureId: String,
      lrn: LocalReferenceNumber
  )(implicit ec: ExecutionContext, hc: HeaderCarrier): Future[Option[CC015CType]] =
    (for {
      messageMetaData <- OptionT(getMessageMetaData(departureId, DeclarationData, DeclarationAmendment))
      message <- messageMetaData.messageType match {
        case DeclarationData =>
          OptionT.liftF(getMessage[CC015CType](departureId, messageMetaData.id))
        case DeclarationAmendment =>
          OptionT.liftF(getMessage[CC013CType](departureId, messageMetaData.id).map(_.toCC015CType(lrn)))
        case _ =>
          OptionT[Future, CC015CType](Future.successful(None))
      }
    } yield message).value

  def getLRN(departureId: String)(implicit hc: HeaderCarrier): Future[LocalReferenceNumber] =
    departureMovementConnector.getLRN(departureId)

  private def getMessage[T](departureId: String, messageId: String)(
      implicit hc: HeaderCarrier,
      format: XMLFormat[T]
  ): Future[T] =
    departureMovementConnector.getMessage(departureId, messageId)

  // To reduce the overhead we call this once in the IndexController rather than repeatedly through an action
  // Otherwise we would have to fetch the LRN and IE013/IE015 each time
  def canSubmitPresentationNotification(
      departureId: String,
      lrn: LocalReferenceNumber,
      additionalDeclarationType: String
  )(implicit ec: ExecutionContext, hc: HeaderCarrier): Future[Boolean] =
    additionalDeclarationType match
      case PreLodged =>
        getMessages(departureId).map {
          _.map(_.messageType) match {
            case PositiveAcknowledgement :: _        => true
            case AmendmentAcceptance :: _            => true
            case ControlDecisionNotification :: _    => true
            case RejectionFromOfficeOfDeparture :: _ => true
            case x =>
              logger.warn(s"[$departureId] Cannot continue with messages: ${x.mkString(", ")}")
              false
          }
        }
      case _ =>
        logger.warn(s"[$departureId] Cannot continue with additional declaration type: $additionalDeclarationType")
        Future.successful(false)

}
