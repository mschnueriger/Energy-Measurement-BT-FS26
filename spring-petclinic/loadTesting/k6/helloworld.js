import http from 'k6/http';
import { sleep } from 'k6';

import { PetClinic} from "../petclinic.routes.js";

export const options = {
    iterations: 10,
};

// The default exported function is gonna be picked up by k6 as the entry point for the test script. It will be executed repeatedly in "iterations" for the whole duration of the test.
export default function () {
    // Open start page
    http.get(PetClinic.START);
    sleep(1);
    // Navigate to 'find owner'-page
    http.get(PetClinic.FIND_OWNERS);
    sleep(1);
    // Search for a specific owner
    http.get(PetClinic.FIND_SPECIFIC_OWNER);
}
