const PETCLINIC_BASE_URL = 'http://localhost:8080';

export const PetClinic = {
    START: PETCLINIC_BASE_URL,
    FIND_OWNERS: PETCLINIC_BASE_URL + '/' + '/owners/find',
    FIND_SPECIFIC_OWNER: PETCLINIC_BASE_URL + '/owners/find?lastName=Muster',
}
