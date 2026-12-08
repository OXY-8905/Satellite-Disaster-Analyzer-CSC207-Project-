package data_access;

import use_case.compare_imagery.CompareImageryDataAccessInterface;
import use_case.compare_imagery.FakeImageryDataAccessObject;

/**
 * The test fake meets the picture-source contract, so interactor tests that use it are fair.
 * Owner: Youssef.
 */
class FakeImageryContractTest extends ImageryContractTest {

    @Override
    CompareImageryDataAccessInterface createSource() {
        return new FakeImageryDataAccessObject().with(KNOWN, COLOUR);
    }
}
