import XCTest

class BuyPage {

  let app: XCUIApplication

  init(app: XCUIApplication) {
    self.app = app
  }

  // MARK: - Elements

  // Detect the Buy screen by its amount keypad; "Buy" static text also exists on Home.
  var buyTitle: XCUIElement {
    app.staticTexts["5"].firstMatch
  }

  var bitcoin: XCUIElement {
    app.otherElements.matching(
      NSPredicate(format: "label == 'Bitcoin'")
    ).firstMatch
  }

  var amountKeypadKey: XCUIElement {
    app.descendants(matching: .any)
      .matching(NSPredicate(format: "label == '5' OR identifier == '5'"))
      .firstMatch
  }

  var chooseCrypto: XCUIElement {
    app.descendants(matching: .any)
      .matching(NSPredicate(format: "label == 'Choose Crypto'"))
      .firstMatch
  }

  var selectedBitcoinCurrency: XCUIElement {
    app.descendants(matching: .any)
      .matching(
        NSPredicate(
          format: "label == 'Bitcoin' OR label CONTAINS 'Bitcoin, BTC' OR label CONTAINS 'BTC'"
        )
      )
      .firstMatch
  }

  // MARK: - Validations

  func isBuyPageTitleDisplayed(timeout: TimeInterval = 30) -> Bool {
    return buyTitle.waitForExistence(timeout: timeout)
  }

  /// Buy screen from Wallet View: amount keypad plus a currency selector.
  func isBuyAmountAndCurrencyScreenDisplayed(timeout: TimeInterval = 90) -> Bool {
    let deadline = Date().addingTimeInterval(timeout)
    while Date() < deadline {
      let amountReady = amountKeypadKey.exists
      let currencyReady =
        selectedBitcoinCurrency.exists || chooseCrypto.exists || bitcoin.exists
      if amountReady && currencyReady {
        return true
      }
      RunLoop.current.run(until: Date().addingTimeInterval(0.4))
    }
    return amountKeypadKey.exists
      && (selectedBitcoinCurrency.exists || chooseCrypto.exists || bitcoin.exists)
  }
  
  func tapBitcoin() {
    bitcoin.tap()
  }
  

}
