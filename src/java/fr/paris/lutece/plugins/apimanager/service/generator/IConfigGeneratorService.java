/*
 * Copyright (c) 2002-2025, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.apimanager.service.generator;

import fr.paris.lutece.plugins.apimanager.business.client.Client;
import fr.paris.lutece.plugins.apimanager.business.environement.Environement;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.subscription.Subscription;
import fr.paris.lutece.portal.service.util.AppException;

import java.util.List;

public interface IConfigGeneratorService
{

    String BEAN_NAME = "apimanager.configGeneratorService";

    void generateOauth2Client(final Client client, final Environement environment, final String comment, final String user ) throws AppException;

    void generateSubscriptions(final List<Subscription> subscriptions, final String comment, final String user ) throws AppException;

    void deleteOauth2Client( final Client client, final Environement environment, final String user ) throws AppException;

    void deleteSubscriptions( final List<Subscription> subscriptions, final String comment, final String user ) throws AppException;

    /**
     * Removes the published gateway configuration of the given resources, whatever their subscribers. Used when a resource has no
     * subscriber left, and to unpublish an API.
     *
     * @param resources
     *            the resources, with their plan and environment
     * @param comment
     *            the comment of the change
     * @param user
     *            the user
     * @throws AppException
     *             if the configuration cannot be removed
     */
    void deleteResources( final List<Resource> resources, final String comment, final String user ) throws AppException;

    /**
     * Aligns the published gateway configuration with the APIM: on the branch of each environment, from a fresh copy of the
     * repository, removes every route that is not one of the expected resources. The repository only holds what the APIM publishes,
     * so a route of a deleted resource, of an unpublished or archived API, or added by hand, is removed. An environment without
     * branch is skipped.
     *
     * @param expectedResources
     *            the resources whose route must stay published, with their plan and environment
     * @param environments
     *            the environments to align
     * @param comment
     *            the comment of the change
     * @param user
     *            the user
     * @throws AppException
     *             if the configuration cannot be aligned
     */
    void alignResources( final List<Resource> expectedResources, final List<Environement> environments, final String comment, final String user )
            throws AppException;
}
