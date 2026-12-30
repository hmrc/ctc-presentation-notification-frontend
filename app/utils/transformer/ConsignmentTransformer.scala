/*
 * Copyright 2024 HM Revenue & Customs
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

package utils.transformer

import generated.ConsignmentType23
import models.UserAnswers
import pages.transport.border.{AddBorderModeOfTransportYesNoPage, BorderModeOfTransportPage}
import pages.transport.{AddInlandModeOfTransportYesNoPage, ContainerIndicatorPage, InlandModePage}
import services.TransportModeCodesService
import uk.gov.hmrc.http.HeaderCarrier

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class ConsignmentTransformer @Inject() (
    departureTransportMeansTransformer: DepartureTransportMeansTransformer,
    transportEquipmentTransformer: TransportEquipmentTransformer,
    placeOfLoadingTransformer: PlaceOfLoadingTransformer,
    activeBorderTransportMeansTransformer: ActiveBorderTransportMeansTransformer,
    locationOfGoodsTransformer: LocationOfGoodsTransformer,
    transportModeCodesService: TransportModeCodesService
)(implicit ec: ExecutionContext)
    extends PageTransformer {

  def transform(consignment: ConsignmentType23)(implicit hc: HeaderCarrier): UserAnswers => Future[UserAnswers] =
    set(AddBorderModeOfTransportYesNoPage, consignment.modeOfTransportAtTheBorder.isDefined)
      .andThen(set(AddInlandModeOfTransportYesNoPage, consignment.inlandModeOfTransport.isDefined))
      .andThen(
        set(BorderModeOfTransportPage, consignment.modeOfTransportAtTheBorder, transportModeCodesService.getBorderMode)
      )
      .andThen(set(InlandModePage, consignment.inlandModeOfTransport, transportModeCodesService.getInlandMode))
      .andThen(placeOfLoadingTransformer.transform(consignment.PlaceOfLoading))
      .andThen(set(ContainerIndicatorPage, consignment.containerIndicator.map(_.toBoolean)))
      .andThen(departureTransportMeansTransformer.transform(consignment.DepartureTransportMeans))
      .andThen(activeBorderTransportMeansTransformer.transform(consignment.ActiveBorderTransportMeans))
      .andThen(transportEquipmentTransformer.transform(consignment.TransportEquipment))
      .andThen(locationOfGoodsTransformer.transform(consignment.LocationOfGoods))

}
